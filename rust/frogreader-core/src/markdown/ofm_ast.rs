//! Obsidian Flavored Markdown AST walker and semantic HTML emitter.
//!
//! Operates directly on the `comrak` AST so code spans, code fences, and math
//! nodes are never corrupted, and emits clean semantic HTML with `data-frog-*`
//! markers for `html_mapper.rs`.
//!
//! Includes clean extension hooks for Stage 2 (Callouts, syntax highlighting),
//! Stage 3 (LaTeX -> MathML), and Stage 4 (Mermaid fences).

use std::collections::{HashMap, HashSet};

use comrak::nodes::{ListType, NodeCodeBlock, NodeValue, TableAlignment};
use comrak::Node;

use crate::latex_math::to_mathml;
use crate::markdown::frontmatter::{parse_yaml_frontmatter, render_properties_html};
use crate::markdown::sanitize::{
    escape_html_attr, escape_html_text, extract_html_attr, sanitize_html_fragment, sanitize_url,
};
use crate::text_book::{heading_slug, heading_slugs, MAX_MARKDOWN_DEPTH};

const MAX_TRANSCLUSION_DEPTH: usize = 4;
const MAX_BUNDLE_LOCAL_TRANSCLUSION_BYTES: usize = 1024 * 1024;
/// Blocks embedded in one another multiply: a few kilobytes could ask for gigabytes.
const MAX_LOCAL_TRANSCLUSION_BYTES: usize = 16 * 1024 * 1024;

/// Verifies that the parsed `comrak` AST does not exceed `MAX_MARKDOWN_DEPTH`.
pub(crate) fn check_ast_depth<'a>(root: Node<'a>) -> Result<(), String> {
    let mut stack: Vec<(Node<'a>, usize)> = Vec::new();
    for child in root.children() {
        stack.push((child, 1));
    }
    while let Some((node, depth)) = stack.pop() {
        if depth > MAX_MARKDOWN_DEPTH {
            return Err("Markdown nesting is too deep.".to_owned());
        }
        let extra = match node.data().value {
            NodeValue::Table(_) => 2, // Table -> TableRow -> TableCell
            _ => 0,
        };
        if depth + extra > MAX_MARKDOWN_DEPTH {
            return Err("Markdown nesting is too deep.".to_owned());
        }
        for child in node.children() {
            stack.push((child, depth + 1));
        }
    }
    Ok(())
}

/// Extracts the plain text of the first heading in document order, matching
/// FrogReader's title extraction rules (returns `None` if no heading or if the
/// first heading is blank).
pub(crate) fn extract_first_heading_text<'a>(root: Node<'a>) -> Option<String> {
    let mut stack: Vec<Node<'a>> = root.children().collect();
    stack.reverse();
    while let Some(node) = stack.pop() {
        match node.data().value {
            NodeValue::Heading(_) => {
                let text = extract_plain_text(node, true);
                return if text.is_empty() { None } else { Some(text) };
            }
            NodeValue::BlockQuote
            | NodeValue::List(_)
            | NodeValue::Item(_)
            | NodeValue::TaskItem(_) => {
                let children: Vec<_> = node.children().collect();
                for child in children.into_iter().rev() {
                    stack.push(child);
                }
            }
            _ => {}
        }
    }
    None
}

/// Collects plain text of an inline subtree. When `include_raw_html` is true,
/// `HtmlInline` literals are included (matching Jsoup's heading text extraction).
pub(crate) fn extract_plain_text<'a>(root: Node<'a>, include_raw_html: bool) -> String {
    let mut raw = String::new();
    let mut stack: Vec<Node<'a>> = root.children().collect();
    stack.reverse();
    while let Some(node) = stack.pop() {
        match &node.data().value {
            NodeValue::Text(s) => raw.push_str(s),
            NodeValue::Code(c) => raw.push_str(&c.literal),
            NodeValue::Math(m) => raw.push_str(&m.literal),
            NodeValue::HtmlInline(h) => {
                if include_raw_html {
                    raw.push_str(h);
                }
            }
            NodeValue::SoftBreak | NodeValue::LineBreak => raw.push(' '),
            NodeValue::BlockId(_)
            | NodeValue::CommentInline(_)
            | NodeValue::MultilineComment(_) => {}
            _ => {
                let children: Vec<_> = node.children().collect();
                for child in children.into_iter().rev() {
                    stack.push(child);
                }
            }
        }
    }
    normalize_html_whitespace(&raw)
}

fn normalize_html_whitespace(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    let mut in_ws = false;
    for ch in raw.chars() {
        if matches!(ch, ' ' | '\t' | '\n' | '\r' | '\x0c') {
            if !in_ws && !out.is_empty() {
                out.push(' ');
            }
            in_ws = true;
        } else {
            out.push(ch);
            in_ws = false;
        }
    }
    out.trim_end_matches(' ').to_owned()
}

/// Renders a parsed `comrak` AST to sanitized, semantic FrogReader HTML.
pub(crate) fn render_document<'a>(root: Node<'a>, bundle_note: bool) -> Result<String, String> {
    check_ast_depth(root)?;
    let index = DocumentIndex::build(root);
    let mut renderer = OfmRenderer {
        index,
        bundle_note,
        out: String::with_capacity(4096),
        heading_cursor: 0,
        active_transclusions: HashSet::new(),
        transclude_depth: 0,
        transclusion_start: 0,
        transclusion_remaining: if bundle_note {
            MAX_BUNDLE_LOCAL_TRANSCLUSION_BYTES
        } else {
            MAX_LOCAL_TRANSCLUSION_BYTES
        },
        last_inline_char: None,
    };
    renderer.render_root(root);
    Ok(renderer.out)
}

#[inline]
fn node_key(node: Node<'_>) -> usize {
    node as *const _ as usize
}

/// Pre-indexed headings, block IDs, and standalone block-ID paragraphs.
struct DocumentIndex<'a> {
    /// Deduplicated GitHub-style slugs in heading document order.
    heading_slug_list: Vec<String>,
    /// Lookup from normalized lowercase Obsidian heading text -> slug.
    heading_by_name: HashMap<String, String>,
    /// Block node pointer -> attached block ID (without leading `^`).
    block_ids: HashMap<usize, String>,
    /// Standalone `^block-id` paragraphs that were attached to their preceding sibling.
    consumed_block_id_paras: HashSet<usize>,
    /// Block ID (without leading `^`) -> AST node for local `![[#^id]]` transclusion.
    block_id_targets: HashMap<String, Node<'a>>,
}

impl<'a> DocumentIndex<'a> {
    fn build(root: Node<'a>) -> Self {
        // 1. Collect headings in document order (outside footnote definitions).
        let mut heading_texts = Vec::new();
        collect_headings_recursive(root, &mut heading_texts);
        let heading_slug_list = heading_slugs(&heading_texts);
        let mut heading_by_name = HashMap::with_capacity(heading_texts.len());
        for (raw_text, slug) in heading_texts.iter().zip(heading_slug_list.iter()) {
            let key = raw_text.trim().to_lowercase();
            heading_by_name.entry(key).or_insert_with(|| slug.clone());
            let slug_key = slug.to_lowercase();
            heading_by_name
                .entry(slug_key)
                .or_insert_with(|| slug.clone());
        }

        // 2. Scan for inline trailing `^id` (`NodeValue::BlockId`) and standalone `^id` paragraphs.
        let mut block_ids = HashMap::new();
        let mut consumed_block_id_paras = HashSet::new();
        let mut block_id_targets = HashMap::new();
        index_block_ids(
            root,
            &mut block_ids,
            &mut consumed_block_id_paras,
            &mut block_id_targets,
        );

        Self {
            heading_slug_list,
            heading_by_name,
            block_ids,
            consumed_block_id_paras,
            block_id_targets,
        }
    }

    fn resolve_heading_slug(&self, raw_heading: &str) -> String {
        // Obsidian nested headings like `#Parent#Child` resolve against the deepest segment first.
        let candidate = raw_heading.rsplit('#').next().unwrap_or(raw_heading).trim();
        let lower = candidate.to_lowercase();
        if let Some(slug) = self.heading_by_name.get(&lower) {
            return slug.clone();
        }
        let slugified = heading_slug(candidate);
        if let Some(slug) = self.heading_by_name.get(&slugified) {
            return slug.clone();
        }
        slugified
    }
}

fn collect_headings_recursive<'a>(container: Node<'a>, out: &mut Vec<String>) {
    for child in container.children() {
        match child.data().value {
            NodeValue::Heading(_) => {
                out.push(extract_plain_text(child, true));
            }
            NodeValue::BlockQuote
            | NodeValue::List(_)
            | NodeValue::Item(_)
            | NodeValue::TaskItem(_) => {
                collect_headings_recursive(child, out);
            }
            _ => {}
        }
    }
}

fn index_block_ids<'a>(
    container: Node<'a>,
    block_ids: &mut HashMap<usize, String>,
    consumed: &mut HashSet<usize>,
    targets: &mut HashMap<String, Node<'a>>,
) {
    let mut prev_sibling: Option<Node<'a>> = None;
    for child in container.children() {
        match child.data().value {
            NodeValue::Paragraph => {
                if let Some(standalone_id) = standalone_block_id_in_paragraph(child) {
                    if let Some(prev) = prev_sibling {
                        let prev_key = node_key(prev);
                        block_ids
                            .entry(prev_key)
                            .or_insert_with(|| standalone_id.clone());
                        targets.entry(standalone_id).or_insert(prev);
                        consumed.insert(node_key(child));
                        continue;
                    }
                }
                if let Some(id) = trailing_block_id_of_block(child) {
                    // If this paragraph is the sole/first paragraph of a list item, attach to the
                    // list item as well if the item has no ID yet, and always register the paragraph.
                    let key = node_key(child);
                    block_ids.entry(key).or_insert_with(|| id.clone());
                    targets.entry(id.clone()).or_insert(child);
                    if let Some(parent) = child.parent() {
                        if matches!(
                            parent.data().value,
                            NodeValue::Item(_) | NodeValue::TaskItem(_)
                        ) {
                            block_ids
                                .entry(node_key(parent))
                                .or_insert_with(|| id.clone());
                            targets.insert(id, parent);
                        }
                    }
                }
            }
            NodeValue::Heading(_) => {
                if let Some(id) = trailing_block_id_of_block(child) {
                    block_ids
                        .entry(node_key(child))
                        .or_insert_with(|| id.clone());
                    targets.entry(id).or_insert(child);
                }
            }
            NodeValue::BlockQuote
            | NodeValue::List(_)
            | NodeValue::Item(_)
            | NodeValue::TaskItem(_)
            | NodeValue::FootnoteDefinition(_) => {
                index_block_ids(child, block_ids, consumed, targets);
            }
            _ => {}
        }
        prev_sibling = Some(child);
    }
}

fn is_valid_block_id(s: &str) -> bool {
    !s.is_empty() && s.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-')
}

/// Checks if a paragraph contains ONLY a standalone `^block-id` token.
fn standalone_block_id_in_paragraph<'a>(para: Node<'a>) -> Option<String> {
    let first = para.first_child()?;
    if first.next_sibling().is_some() {
        return None;
    }
    match &first.data().value {
        NodeValue::Text(t) => {
            let trimmed = t.trim();
            let rest = trimmed.strip_prefix('^')?;
            is_valid_block_id(rest).then(|| rest.to_owned())
        }
        NodeValue::BlockId(bid) => is_valid_block_id(&bid.name).then(|| bid.name.clone()),
        _ => None,
    }
}

/// Checks if a block ends with a `NodeValue::BlockId` or trailing ` ^block-id` text.
fn trailing_block_id_of_block<'a>(block: Node<'a>) -> Option<String> {
    let last = block.last_child()?;
    match &last.data().value {
        NodeValue::BlockId(bid) => is_valid_block_id(&bid.name).then(|| bid.name.clone()),
        NodeValue::Text(t) => extract_trailing_caret_id(t).map(|(id, _)| id.to_owned()),
        _ => None,
    }
}

/// Returns `Some((id, prefix_without_id))` when `text` ends with whitespace + `^id`.
fn extract_trailing_caret_id(text: &str) -> Option<(&str, &str)> {
    let bytes = text.as_bytes();
    let end = bytes.len();
    let mut start = end;
    while start > 0 && (bytes[start - 1].is_ascii_alphanumeric() || bytes[start - 1] == b'-') {
        start -= 1;
    }
    if start == end || start < 2 || bytes[start - 1] != b'^' {
        return None;
    }
    let caret = start - 1;
    let before = &text[..caret];
    let prev_ch = before.chars().next_back()?;
    if !prev_ch.is_whitespace() {
        return None;
    }
    let id = &text[start..end];
    if !is_valid_block_id(id) {
        return None;
    }
    Some((id, before.trim_end_matches([' ', '\t'])))
}

struct OfmRenderer<'a> {
    index: DocumentIndex<'a>,
    bundle_note: bool,
    out: String,
    heading_cursor: usize,
    active_transclusions: HashSet<String>,
    transclude_depth: usize,
    transclusion_start: usize,
    transclusion_remaining: usize,
    last_inline_char: Option<char>,
}

impl<'a> OfmRenderer<'a> {
    #[inline]
    fn push_newline_if_needed(&mut self) {
        if !self.out.is_empty() && !self.out.ends_with('\n') {
            self.out.push('\n');
        }
    }

    fn render_root(&mut self, root: Node<'a>) {
        let mut footnotes: Vec<Node<'a>> = Vec::new();
        for child in root.children() {
            if matches!(child.data().value, NodeValue::FootnoteDefinition(_)) {
                footnotes.push(child);
            } else {
                self.render_block(child, false, None, true);
            }
        }
        if !footnotes.is_empty() {
            self.render_footnotes_section(&footnotes);
        }
    }

    fn render_footnotes_section(&mut self, footnotes: &[Node<'a>]) {
        self.push_newline_if_needed();
        self.out
            .push_str("<section class=\"footnotes\" role=\"doc-endnotes\">\n<hr />\n<ol>\n");
        for &fn_node in footnotes {
            let NodeValue::FootnoteDefinition(ref fdef) = fn_node.data().value else {
                continue;
            };
            let safe_id = safe_footnote_id(&fdef.name);
            self.out.push_str("<li id=\"fn-");
            escape_html_attr(&mut self.out, &safe_id);
            self.out.push_str("\" role=\"doc-footnote\">\n");
            for child in fn_node.children() {
                self.render_block(child, false, None, true);
            }
            self.out.push_str("</li>\n");
        }
        self.out.push_str("</ol>\n</section>\n");
    }

    fn block_id_attr(&self, node: Node<'a>, emit_ids: bool) -> Option<String> {
        if !emit_ids {
            return None;
        }
        self.index.block_ids.get(&node_key(node)).cloned()
    }

    fn write_block_id_attr(&mut self, id: Option<&str>) {
        if let Some(bid) = id {
            self.out.push_str(" id=\"^");
            escape_html_attr(&mut self.out, bid);
            self.out.push('"');
        }
    }

    fn render_block(
        &mut self,
        node: Node<'a>,
        tight: bool,
        leading_task_symbol: Option<char>,
        emit_ids: bool,
    ) {
        if self.index.consumed_block_id_paras.contains(&node_key(node)) {
            return;
        }

        let bid = self.block_id_attr(node, emit_ids);

        match &node.data().value {
            NodeValue::FrontMatter(raw) => {
                let entries = parse_yaml_frontmatter(raw);
                render_properties_html(&entries, &mut self.out);
            }
            NodeValue::Document => {
                for child in node.children() {
                    self.render_block(child, false, None, emit_ids);
                }
            }
            NodeValue::BlockQuote => {
                // Stage 2 extension point for Obsidian callouts (`> [!type]`).
                if self.try_render_callout(node, bid.as_deref(), emit_ids) {
                    return;
                }
                self.push_newline_if_needed();
                self.out.push_str("<blockquote");
                self.write_block_id_attr(bid.as_deref());
                self.out.push_str(">\n");
                for child in node.children() {
                    self.render_block(child, false, None, emit_ids);
                }
                self.out.push_str("</blockquote>\n");
            }
            NodeValue::List(list) => {
                self.push_newline_if_needed();
                match list.list_type {
                    ListType::Bullet => {
                        self.out.push_str("<ul");
                        self.write_block_id_attr(bid.as_deref());
                        self.out.push_str(">\n");
                    }
                    ListType::Ordered => {
                        self.out.push_str("<ol");
                        if list.start != 1 {
                            self.out.push_str(" start=\"");
                            self.out.push_str(&list.start.to_string());
                            self.out.push('"');
                        }
                        self.write_block_id_attr(bid.as_deref());
                        self.out.push_str(">\n");
                    }
                }
                for item in node.children() {
                    self.render_list_item(item, list.list_type, list.tight, emit_ids);
                }
                match list.list_type {
                    ListType::Bullet => self.out.push_str("</ul>\n"),
                    ListType::Ordered => self.out.push_str("</ol>\n"),
                }
            }
            NodeValue::Item(_) | NodeValue::TaskItem(_) => {
                // Handled by `render_list_item`, but handle direct invocation (e.g. transclusion).
                self.render_list_item(node, ListType::Bullet, tight, emit_ids);
            }
            NodeValue::Heading(heading) => {
                self.push_newline_if_needed();
                let slug = if emit_ids {
                    let s = self
                        .index
                        .heading_slug_list
                        .get(self.heading_cursor)
                        .cloned()
                        .unwrap_or_default();
                    self.heading_cursor += 1;
                    s
                } else {
                    String::new()
                };
                let level = heading.level.clamp(1, 6);
                let tag_ch = (b'0' + level) as char;
                self.out.push('<');
                self.out.push('h');
                self.out.push(tag_ch);
                if emit_ids {
                    self.out.push_str(" id=\"");
                    escape_html_attr(&mut self.out, &slug);
                    self.out.push('"');
                }
                self.out.push('>');
                self.render_inlines_of(node, true, false);
                self.out.push_str("</h");
                self.out.push(tag_ch);
                self.out.push_str(">\n");
            }
            NodeValue::Paragraph => {
                // Avoid duplicating id on inner <p> when parent <li> already emitted it.
                let para_bid = if emit_ids {
                    let parent_has_same = node.parent().is_some_and(|p| {
                        matches!(p.data().value, NodeValue::Item(_) | NodeValue::TaskItem(_))
                            && self.index.block_ids.get(&node_key(p)) == bid.as_ref()
                    });
                    if parent_has_same {
                        None
                    } else {
                        bid.as_deref()
                    }
                } else {
                    None
                };

                // A paragraph containing a single embed can emit a block directly.
                if leading_task_symbol.is_none()
                    && self.try_render_standalone_embed_paragraph(node, para_bid)
                {
                    return;
                }

                if !tight {
                    self.push_newline_if_needed();
                    self.out.push_str("<p");
                    self.write_block_id_attr(para_bid);
                    self.out.push('>');
                } else if !self.out.ends_with("<li>") && !self.out.ends_with('>') {
                    self.push_newline_if_needed();
                }

                if let Some(sym) = leading_task_symbol {
                    self.write_task_marker(sym);
                }

                self.render_inlines_of(node, false, false);

                if !tight {
                    self.out.push_str("</p>\n");
                }
            }
            NodeValue::CodeBlock(ncb) => {
                self.render_code_block(ncb, bid.as_deref());
            }
            NodeValue::HtmlBlock(nhb) => {
                self.render_html_block(&nhb.literal);
            }
            NodeValue::ThematicBreak(_) => {
                self.push_newline_if_needed();
                self.out.push_str("<hr />\n");
            }
            NodeValue::Table(tbl) => {
                self.render_table(node, &tbl.alignments, bid.as_deref());
            }
            NodeValue::MathBlock(nmb) => {
                self.render_block_math(&nmb.literal, bid.as_deref());
            }
            NodeValue::MultilineComment(_) | NodeValue::FootnoteDefinition(_) => {}
            _ => {
                for child in node.children() {
                    self.render_block(child, tight, None, emit_ids);
                }
            }
        }
    }

    fn render_list_item(
        &mut self,
        item: Node<'a>,
        list_type: ListType,
        tight: bool,
        emit_ids: bool,
    ) {
        let bid = self.block_id_attr(item, emit_ids);
        let task_sym = match &item.data().value {
            NodeValue::TaskItem(ti) => Some(ti.symbol.unwrap_or(' ')),
            _ => None,
        };

        self.out.push_str("<li");
        if task_sym.is_some() && list_type == ListType::Bullet {
            self.out.push_str(" data-frog-task-item=\"1\"");
        }
        self.write_block_id_attr(bid.as_deref());
        self.out.push('>');

        let mut remaining_task = task_sym;
        let mut first_child = true;
        for child in item.children() {
            if self
                .index
                .consumed_block_id_paras
                .contains(&node_key(child))
            {
                continue;
            }
            let is_para = matches!(child.data().value, NodeValue::Paragraph);
            if first_child && is_para && remaining_task.is_some() {
                let sym = remaining_task.take();
                self.render_block(child, tight, sym, emit_ids);
            } else {
                if let Some(sym) = remaining_task.take() {
                    self.write_task_marker(sym);
                }
                if tight && !first_child && !self.out.ends_with('\n') {
                    self.out.push('\n');
                }
                self.render_block(child, tight, None, emit_ids);
            }
            first_child = false;
        }
        if let Some(sym) = remaining_task.take() {
            self.write_task_marker(sym);
        }
        self.out.push_str("</li>\n");
    }

    fn write_task_marker(&mut self, symbol: char) {
        self.out.push_str("<span data-frog-task=\"");
        let mut buf = [0u8; 4];
        let s = symbol.encode_utf8(&mut buf);
        escape_html_attr(&mut self.out, s);
        self.out.push_str("\"></span>");
    }

    /// Stage 2 Obsidian Callouts (`> [!type][+-]? optional title`).
    ///
    /// Canonicalizes all 13 Obsidian types + 14 aliases case-insensitively
    /// (unknown types fall back to `"note"`), preserves inline formatting in
    /// the title, handles title-only callouts and fold markers (`-`/`+`), and
    /// recursively renders nested callouts, lists, tables, and code blocks.
    fn try_render_callout(
        &mut self,
        node: Node<'a>,
        block_id: Option<&str>,
        emit_ids: bool,
    ) -> bool {
        let Some(first_block) = node.first_child() else {
            return false;
        };
        if !matches!(first_block.data().value, NodeValue::Paragraph) {
            return false;
        }
        let Some(first_inline) = first_block.first_child() else {
            return false;
        };
        let NodeValue::Text(ref first_text) = first_inline.data().value else {
            return false;
        };
        let Some((raw_type, fold_attr, title_prefix)) =
            parse_callout_marker(first_text, first_inline.next_sibling())
        else {
            return false;
        };

        let canonical_type = canonical_callout_type(&raw_type);
        let first_para_bid = self.block_id_attr(first_block, emit_ids);

        // Partition `first_block` inline children into title inlines (before the
        // first SoftBreak / LineBreak) and body inlines (after that break).
        let mut title_nodes: Vec<Node<'a>> = Vec::new();
        let mut body_nodes: Vec<Node<'a>> = Vec::new();
        let mut seen_break = false;
        let mut sib = first_inline.next_sibling();
        while let Some(curr) = sib {
            let next = curr.next_sibling();
            if !seen_break {
                if matches!(
                    curr.data().value,
                    NodeValue::SoftBreak | NodeValue::LineBreak
                ) {
                    seen_break = true;
                } else {
                    title_nodes.push(curr);
                }
            } else {
                body_nodes.push(curr);
            }
            sib = next;
        }

        let has_explicit_title = !title_prefix.trim().is_empty()
            || title_nodes.iter().any(|n| {
                !matches!(
                    n.data().value,
                    NodeValue::BlockId(_) | NodeValue::CommentInline(_)
                )
            });

        // If title-only and the first paragraph carried a trailing ^block-id, attach it to the callout.
        let container_bid = block_id.or({
            if body_nodes.is_empty() {
                first_para_bid.as_deref()
            } else {
                None
            }
        });

        self.push_newline_if_needed();
        self.out.push_str("<div data-frog-callout=\"");
        self.out.push_str(canonical_type);
        self.out.push_str("\" data-frog-fold=\"");
        self.out.push_str(fold_attr);
        self.out.push('"');
        self.write_block_id_attr(container_bid);
        self.out.push_str(">\n<div data-frog-callout-title=\"1\">");

        if has_explicit_title {
            self.last_inline_char = None;
            let has_trailing_id_in_title = body_nodes.is_empty() && first_para_bid.is_some();
            if title_nodes.is_empty() {
                let mut slice = title_prefix;
                if has_trailing_id_in_title {
                    if let Some((_, prefix)) = extract_trailing_caret_id(slice) {
                        slice = prefix;
                    }
                }
                escape_html_text(&mut self.out, slice.trim_end());
            } else {
                let first_is_block_id =
                    matches!(title_nodes[0].data().value, NodeValue::BlockId(_));
                let prefix_slice = if first_is_block_id {
                    title_prefix.trim_end_matches([' ', '\t'])
                } else {
                    title_prefix
                };
                if !prefix_slice.is_empty() {
                    escape_html_text(&mut self.out, prefix_slice);
                    self.last_inline_char = prefix_slice.chars().next_back();
                }
                self.render_inline_slice(&title_nodes, true, false, has_trailing_id_in_title);
            }
        } else {
            let default_title = default_callout_title(&raw_type);
            escape_html_text(&mut self.out, &default_title);
        }
        self.out.push_str("</div>\n");

        if !body_nodes.is_empty() {
            let body_has_content = body_nodes.iter().any(|n| {
                !matches!(
                    n.data().value,
                    NodeValue::BlockId(_) | NodeValue::CommentInline(_)
                )
            });
            if body_has_content {
                self.out.push_str("<p");
                self.write_block_id_attr(first_para_bid.as_deref());
                self.out.push('>');
                self.last_inline_char = None;
                self.render_inline_slice(&body_nodes, false, false, first_para_bid.is_some());
                self.out.push_str("</p>\n");
            }
        }

        let mut next_block = first_block.next_sibling();
        while let Some(child) = next_block {
            self.render_block(child, false, None, emit_ids);
            next_block = child.next_sibling();
        }

        self.out.push_str("</div>\n");
        true
    }

    fn render_inline_slice(
        &mut self,
        nodes: &[Node<'a>],
        in_heading: bool,
        in_link: bool,
        has_trailing_block_id: bool,
    ) {
        for (idx, &node) in nodes.iter().enumerate() {
            let next = nodes.get(idx + 1).copied();
            let is_last = idx + 1 == nodes.len();
            if matches!(node.data().value, NodeValue::BlockId(_)) {
                continue;
            }
            if let NodeValue::Text(ref t) = node.data().value {
                let mut slice: &str = t;
                if next.is_some_and(|n| matches!(n.data().value, NodeValue::BlockId(_))) {
                    slice = slice.trim_end_matches([' ', '\t']);
                } else if is_last && has_trailing_block_id {
                    if let Some((_, prefix)) = extract_trailing_caret_id(slice) {
                        slice = prefix;
                    }
                }
                self.render_text_with_tags(slice, !in_heading && !in_link);
                continue;
            }
            self.render_inline(node, in_heading, in_link);
        }
    }

    fn try_render_mermaid_fence(&mut self, literal: &str, block_id: Option<&str>) -> bool {
        if literal.len() > super::MAX_MERMAID_SOURCE_BYTES || literal.trim().is_empty() {
            return false;
        }
        self.push_newline_if_needed();
        self.out.push_str("<div data-frog-mermaid=\"");
        escape_html_attr(&mut self.out, literal);
        self.out.push('"');
        self.write_block_id_attr(block_id);
        self.out.push_str("></div>\n");
        true
    }

    /// Stage 2 hook for syntax highlighting inside `<pre><code>`.
    /// In Stage 1 writes HTML-escaped literal text.
    fn write_code_block_body(&mut self, _lang: &str, literal: &str) {
        escape_html_text(&mut self.out, literal);
    }

    /// Convert inline LaTeX, preserving the original source when it is invalid.
    fn render_inline_math(&mut self, literal: &str, display: bool) {
        if let Some(mathml) = to_mathml(literal, display, None) {
            self.out.push_str(&mathml);
        } else {
            self.out.push_str("<span data-math-style=\"");
            self.out
                .push_str(if display { "display" } else { "inline" });
            self.out.push_str("\">");
            escape_html_text(&mut self.out, literal);
            self.out.push_str("</span>");
        }
        self.last_inline_char = Some('$');
    }

    /// Convert display LaTeX with the block ID on the resulting MathML element.
    fn render_block_math(&mut self, literal: &str, block_id: Option<&str>) {
        self.push_newline_if_needed();
        if let Some(mathml) = to_mathml(literal, true, block_id) {
            self.out.push_str(&mathml);
            self.out.push('\n');
        } else {
            self.out.push_str("<div data-math-style=\"display\"");
            self.write_block_id_attr(block_id);
            self.out.push('>');
            escape_html_text(&mut self.out, literal);
            self.out.push_str("</div>\n");
        }
    }

    fn render_code_block(&mut self, ncb: &NodeCodeBlock, block_id: Option<&str>) {
        let lang = ncb.info.split_whitespace().next().unwrap_or("");

        if ncb.fenced && lang.eq_ignore_ascii_case("query") {
            let summary = first_non_empty_line(&ncb.literal).unwrap_or("Search query");
            self.write_embed_card("query", summary, &format!("Query: {summary}"));
            return;
        }
        if ncb.fenced && lang.eq_ignore_ascii_case("base") {
            let summary = extract_base_summary(&ncb.literal);
            self.write_embed_card("base", &summary, &format!("Base: {summary}"));
            return;
        }
        if ncb.fenced
            && lang.eq_ignore_ascii_case("mermaid")
            && self.try_render_mermaid_fence(&ncb.literal, block_id)
        {
            return;
        }

        self.push_newline_if_needed();
        self.out.push_str("<div data-frog-code-block=\"1\"");
        if ncb.fenced && !lang.is_empty() {
            self.out.push_str(" data-frog-code-lang=\"");
            escape_html_attr(&mut self.out, lang);
            self.out.push('"');
        }
        self.out.push_str(">\n<pre");
        self.write_block_id_attr(block_id);
        self.out.push_str("><code");
        if ncb.fenced && !lang.is_empty() {
            self.out.push_str(" class=\"language-");
            escape_html_attr(&mut self.out, lang);
            self.out.push('"');
        }
        self.out.push('>');
        self.write_code_block_body(lang, &ncb.literal);
        self.out.push_str("</code></pre>\n</div>\n");
    }

    fn render_html_block(&mut self, raw: &str) {
        if let Some((target, summary)) = try_parse_iframe_embed(raw) {
            self.write_embed_card("web", &target, &summary);
            return;
        }
        let clean = sanitize_html_fragment(raw);
        if !clean.trim().is_empty() {
            self.push_newline_if_needed();
            let wrap_md_table = clean.contains("<table");
            if wrap_md_table {
                self.out.push_str("<div data-frog-md-table=\"1\">\n");
            }
            self.out.push_str(&clean);
            if !clean.ends_with('\n') {
                self.out.push('\n');
            }
            if wrap_md_table {
                self.out.push_str("</div>\n");
            }
        }
    }

    fn render_table(
        &mut self,
        table: Node<'a>,
        alignments: &[TableAlignment],
        block_id: Option<&str>,
    ) {
        self.push_newline_if_needed();
        self.out.push_str("<div data-frog-md-table=\"1\">\n<table");
        self.write_block_id_attr(block_id);
        self.out.push_str(">\n");

        let mut in_tbody = false;
        for row in table.children() {
            let NodeValue::TableRow(ref tr) = row.data().value else {
                continue;
            };
            if tr.header {
                self.out.push_str("<thead>\n<tr>\n");
                for (col_idx, cell) in row.children().enumerate() {
                    self.out.push_str("<th");
                    self.write_table_align(alignments.get(col_idx).copied());
                    self.out.push('>');
                    self.render_inlines_of(cell, false, false);
                    self.out.push_str("</th>\n");
                }
                self.out.push_str("</tr>\n</thead>\n");
            } else {
                if !in_tbody {
                    self.out.push_str("<tbody>\n");
                    in_tbody = true;
                }
                self.out.push_str("<tr>\n");
                for (col_idx, cell) in row.children().enumerate() {
                    self.out.push_str("<td");
                    self.write_table_align(alignments.get(col_idx).copied());
                    self.out.push('>');
                    self.render_inlines_of(cell, false, false);
                    self.out.push_str("</td>\n");
                }
                self.out.push_str("</tr>\n");
            }
        }
        if in_tbody {
            self.out.push_str("</tbody>\n");
        }
        self.out.push_str("</table>\n</div>\n");
    }

    fn write_table_align(&mut self, align: Option<TableAlignment>) {
        match align {
            Some(TableAlignment::Left) => self.out.push_str(" align=\"left\""),
            Some(TableAlignment::Center) => self.out.push_str(" align=\"center\""),
            Some(TableAlignment::Right) => self.out.push_str(" align=\"right\""),
            _ => {}
        }
    }

    fn try_render_standalone_embed_paragraph(
        &mut self,
        para: Node<'a>,
        block_id: Option<&str>,
    ) -> bool {
        let Some(first) = para.first_child() else {
            return false;
        };
        if first.next_sibling().is_some() {
            return false;
        }
        let first_data = first.data();
        let bundle_image = self.bundle_note
            && match &first_data.value {
                NodeValue::WikiLink(wl) => {
                    wl.embed
                        && is_image_path(&wl.url, self.bundle_note)
                        && is_relative_bundle_target(&wl.url)
                }
                NodeValue::Image(link) => is_relative_bundle_target(&link.url),
                _ => false,
            };
        if bundle_image {
            // The mapper emits an image directly when it is outside a paragraph.
            self.push_newline_if_needed();
            self.out.push_str("<div");
            self.write_block_id_attr(block_id);
            self.out.push('>');
            self.render_inline(first, false, false);
            self.out.push_str("</div>\n");
            return true;
        }

        match &first_data.value {
            NodeValue::WikiLink(wl) if wl.embed => {
                let url = self.wikilink_url(&wl.url);
                if !is_image_path(url, self.bundle_note) {
                    self.render_wikilink_embed(first, url);
                    return true;
                }
                false
            }
            NodeValue::Image(link) if is_youtube_url(&link.url) => {
                let safe = sanitize_url(&link.url);
                let alt = extract_plain_text(first, false);
                let label = if !alt.is_empty() {
                    alt
                } else if !link.title.is_empty() {
                    link.title.clone()
                } else {
                    format!("YouTube: {safe}")
                };
                self.write_embed_card("web", &safe, &label);
                true
            }
            _ => false,
        }
    }

    fn write_embed_card(&mut self, kind: &str, target: &str, summary: &str) {
        self.push_newline_if_needed();
        self.out.push_str("<div data-frog-embed-kind=\"");
        escape_html_attr(&mut self.out, kind);
        self.out.push_str("\" data-frog-embed-target=\"");
        escape_html_attr(&mut self.out, target);
        self.out.push_str("\">");
        escape_html_text(&mut self.out, summary);
        self.out.push_str("</div>\n");
    }

    fn render_inlines_of(&mut self, parent: Node<'a>, in_heading: bool, in_link: bool) {
        self.last_inline_char = None;
        let last_child = parent.last_child();
        let has_trailing_block_id = self.index.block_ids.contains_key(&node_key(parent))
            || parent.parent().is_some_and(|p| {
                matches!(p.data().value, NodeValue::Item(_) | NodeValue::TaskItem(_))
                    && self.index.block_ids.contains_key(&node_key(p))
            });

        let mut child = parent.first_child();
        while let Some(node) = child {
            let next = node.next_sibling();
            let is_last = last_child.is_some_and(|l| node_key(l) == node_key(node));

            // Skip trailing `NodeValue::BlockId` and trim trailing space right before it.
            if matches!(node.data().value, NodeValue::BlockId(_)) {
                child = next;
                continue;
            }

            if let NodeValue::Text(ref t) = node.data().value {
                let mut slice: &str = t;
                // If the very next sibling is a `BlockId`, trim trailing spaces before it.
                if next.is_some_and(|n| matches!(n.data().value, NodeValue::BlockId(_))) {
                    slice = slice.trim_end_matches([' ', '\t']);
                } else if is_last && has_trailing_block_id {
                    if let Some((_, prefix)) = extract_trailing_caret_id(slice) {
                        slice = prefix;
                    }
                }
                self.render_text_with_tags(slice, !in_heading && !in_link);
                child = next;
                continue;
            }

            self.render_inline(node, in_heading, in_link);
            child = next;
        }
    }

    fn render_inline(&mut self, node: Node<'a>, in_heading: bool, in_link: bool) {
        match &node.data().value {
            NodeValue::Text(t) => {
                self.render_text_with_tags(t, !in_heading && !in_link);
            }
            NodeValue::Escaped => {
                // Escaped punctuation (e.g. `\#не тег`): render literally WITHOUT tag scanning.
                for child in node.children() {
                    if let NodeValue::Text(ref t) = child.data().value {
                        escape_html_text(&mut self.out, t);
                        self.last_inline_char = t.chars().next_back().or(self.last_inline_char);
                    } else {
                        self.render_inline(child, true, true);
                    }
                }
            }
            NodeValue::Code(nc) => {
                self.out.push_str("<code>");
                escape_html_text(&mut self.out, &nc.literal);
                self.out.push_str("</code>");
                self.last_inline_char = Some('`');
            }
            NodeValue::SoftBreak => {
                self.out.push('\n');
                self.last_inline_char = Some('\n');
            }
            NodeValue::LineBreak => {
                self.out.push_str("<br />\n");
                self.last_inline_char = Some('\n');
            }
            NodeValue::Emph(_) => {
                self.out.push_str("<em>");
                self.render_inline_children(node, in_heading, in_link);
                self.out.push_str("</em>");
            }
            NodeValue::Strong(_) => {
                self.out.push_str("<strong>");
                self.render_inline_children(node, in_heading, in_link);
                self.out.push_str("</strong>");
            }
            NodeValue::Strikethrough(_) => {
                self.out.push_str("<del>");
                self.render_inline_children(node, in_heading, in_link);
                self.out.push_str("</del>");
            }
            NodeValue::Highlight => {
                self.render_highlight(node, in_heading, in_link);
            }
            NodeValue::Link(link) => {
                if self.bundle_note && is_relative_bundle_target(&link.url) {
                    self.out.push_str("<a data-frog-unresolved-link=\"md:");
                    escape_html_attr(&mut self.out, &link.url);
                } else {
                    let safe = sanitize_url(&link.url);
                    self.out.push_str("<a rel=\"nofollow\" href=\"");
                    escape_html_attr(&mut self.out, &safe);
                }
                self.out.push('"');
                if !link.title.is_empty() {
                    self.out.push_str(" title=\"");
                    escape_html_attr(&mut self.out, &link.title);
                    self.out.push('"');
                }
                self.out.push('>');
                self.render_inline_children(node, in_heading, true);
                self.out.push_str("</a>");
            }
            NodeValue::Image(link) => {
                self.render_markdown_image(node, &link.url, &link.title);
            }
            NodeValue::WikiLink(wl) => {
                let url = self.wikilink_url(&wl.url);
                if wl.embed {
                    self.render_wikilink_embed(node, url);
                } else {
                    self.render_wikilink(node, url);
                }
            }
            NodeValue::FootnoteReference(fref) => {
                let safe_id = safe_footnote_id(&fref.name);
                self.out
                    .push_str("<sup class=\"footnote-ref\"><a href=\"#fn-");
                escape_html_attr(&mut self.out, &safe_id);
                self.out.push_str("\" id=\"fnref-");
                escape_html_attr(&mut self.out, &safe_id);
                if fref.ref_num > 1 {
                    self.out.push('-');
                    self.out.push_str(&fref.ref_num.to_string());
                }
                self.out.push_str("\" role=\"doc-noteref\">");
                self.out.push_str(&fref.ix.to_string());
                self.out.push_str("</a></sup>");
                self.last_inline_char = Some(']');
            }
            NodeValue::Math(nm) => {
                self.render_inline_math(&nm.literal, nm.display_math);
            }
            NodeValue::HtmlInline(raw) => {
                if let Some((target, summary)) = try_parse_iframe_embed(raw) {
                    self.write_embed_card("web", &target, &summary);
                } else {
                    let clean = sanitize_html_fragment(raw);
                    self.out.push_str(&clean);
                    if clean.ends_with('>') {
                        self.last_inline_char = Some('>');
                    }
                }
            }
            NodeValue::BlockId(_) | NodeValue::CommentInline(_) => {}
            _ => {
                self.render_inline_children(node, in_heading, in_link);
            }
        }
    }

    fn render_inline_children(&mut self, parent: Node<'a>, in_heading: bool, in_link: bool) {
        for child in parent.children() {
            self.render_inline(child, in_heading, in_link);
        }
    }

    fn render_highlight(&mut self, node: Node<'a>, in_heading: bool, in_link: bool) {
        let (color_key, strip_node_key, strip_bytes) = detect_highlight_color(node);
        self.out.push_str("<mark data-frog-hl=\"");
        self.out.push_str(color_key);
        self.out.push_str("\">");
        self.render_highlight_subtree(node, strip_node_key, strip_bytes, in_heading, in_link);
        self.out.push_str("</mark>");
    }

    fn render_highlight_subtree(
        &mut self,
        parent: Node<'a>,
        strip_node_key: Option<usize>,
        strip_bytes: usize,
        in_heading: bool,
        in_link: bool,
    ) {
        for child in parent.children() {
            if strip_node_key == Some(node_key(child)) {
                if let NodeValue::Text(ref t) = child.data().value {
                    let rest = t.get(strip_bytes..).unwrap_or("");
                    self.render_text_with_tags(rest, !in_heading && !in_link);
                    continue;
                }
            }
            // If the leading text with emoji sits inside a nested formatting node (e.g. `==**🔴Bold**==`),
            // recurse through formatting wrappers while preserving the strip target.
            if strip_node_key.is_some()
                && matches!(
                    child.data().value,
                    NodeValue::Strong(_) | NodeValue::Emph(_) | NodeValue::Strikethrough(_)
                )
            {
                let (open, close) = match child.data().value {
                    NodeValue::Strong(_) => ("<strong>", "</strong>"),
                    NodeValue::Emph(_) => ("<em>", "</em>"),
                    NodeValue::Strikethrough(_) => ("<del>", "</del>"),
                    _ => unreachable!(),
                };
                self.out.push_str(open);
                self.render_highlight_subtree(
                    child,
                    strip_node_key,
                    strip_bytes,
                    in_heading,
                    in_link,
                );
                self.out.push_str(close);
            } else {
                self.render_inline(child, in_heading, in_link);
            }
        }
    }

    fn render_markdown_image(&mut self, node: Node<'a>, raw_url: &str, title: &str) {
        if is_youtube_url(raw_url) {
            let safe = sanitize_url(raw_url);
            let alt = extract_plain_text(node, false);
            let label = if !alt.is_empty() {
                alt
            } else if !title.is_empty() {
                title.to_owned()
            } else {
                format!("YouTube: {safe}")
            };
            self.write_embed_card("web", &safe, &label);
            return;
        }

        let raw_alt = extract_plain_text(node, false);
        let (clean_alt, width, height) = parse_obsidian_alt_dimensions(&raw_alt);
        let safe_src = self.image_src(raw_url, "md:");

        self.write_img_tag(&safe_src, &clean_alt, width, height, title);
    }

    fn render_wikilink(&mut self, node: Node<'a>, url: &str) {
        let label = extract_plain_text(node, false);
        let display = if !label.is_empty() {
            label
        } else {
            default_wikilink_display(url)
        };

        if let Some(after_hash) = url.strip_prefix('#') {
            if let Some(block_id) = after_hash.strip_prefix('^') {
                self.out.push_str("<a href=\"#^");
                escape_html_attr(&mut self.out, block_id.trim());
                self.out.push_str("\">");
                escape_html_text(&mut self.out, &display);
                self.out.push_str("</a>");
            } else {
                let slug = self.index.resolve_heading_slug(after_hash);
                self.out.push_str("<a href=\"#");
                escape_html_attr(&mut self.out, &slug);
                self.out.push_str("\">");
                escape_html_text(&mut self.out, &display);
                self.out.push_str("</a>");
            }
        } else {
            // Cross-file wikilink: non-destructive unresolved link marker in single-file mode.
            self.out.push_str("<a data-frog-unresolved-link=\"");
            if self.bundle_note && is_relative_bundle_target(url) {
                self.out.push_str("wiki:");
            }
            escape_html_attr(&mut self.out, url);
            self.out.push_str("\">");
            escape_html_text(&mut self.out, &display);
            self.out.push_str("</a>");
        }
        self.last_inline_char = display.chars().next_back().or(Some(']'));
    }

    fn render_wikilink_embed(&mut self, node: Node<'a>, url: &str) {
        let raw_alias = extract_plain_text(node, false);
        let explicit_alias = (!raw_alias.is_empty() && raw_alias != url).then_some(raw_alias);

        // 1. Local block transclusion `![[#^local-block]]`.
        if let Some(block_id) = url.strip_prefix("#^").map(str::trim) {
            if !self.try_render_local_transclusion(block_id) {
                self.write_embed_card("note", url, url);
            }
            return;
        }

        // 2. Local heading embed `![[#Heading]]`.
        if let Some(heading) = url.strip_prefix('#') {
            let summary = explicit_alias.unwrap_or_else(|| heading.to_owned());
            self.write_note_embed(url, &summary);
            return;
        }

        // 3. Image embed `![[path.png|120]]` / `![[path.png|180x90]]`.
        if is_image_path(url, self.bundle_note) {
            let (alt_opt, width, height) = match explicit_alias.as_deref() {
                Some(suffix) => parse_wikilink_image_suffix(suffix),
                None => (None, None, None),
            };
            let src = self.image_src(url, "wiki:");
            let alt = alt_opt.unwrap_or_else(|| filename_stem(&normalize_image_src(url)));
            self.write_img_tag(&src, &alt, width, height, "");
            return;
        }

        // 4. Cross-file note or attachment embed (`pdf`, `audio`, `video`, `canvas`, `base`, `note`).
        let kind = classify_embed_kind(url);
        let summary = explicit_alias.unwrap_or_else(|| default_embed_summary(kind, url));
        if kind == "note" {
            self.write_note_embed(url, &summary);
        } else {
            self.write_embed_card(kind, url, &summary);
        }
        self.last_inline_char = Some('\n');
    }

    fn try_render_local_transclusion(&mut self, block_id: &str) -> bool {
        let Some(&target_node) = self.index.block_id_targets.get(block_id) else {
            return false;
        };
        if self.transclude_depth >= MAX_TRANSCLUSION_DEPTH
            || self.active_transclusions.contains(block_id)
        {
            return false;
        }

        let start = self.out.len();
        if self.transclude_depth == 0 {
            self.transclusion_start = start;
        }
        if start - self.transclusion_start >= self.transclusion_remaining {
            return false;
        }

        let last_inline_char = self.last_inline_char;
        self.active_transclusions.insert(block_id.to_owned());
        self.transclude_depth += 1;
        self.push_newline_if_needed();
        self.out
            .push_str("<blockquote data-frog-transclusion=\"1\">\n");
        self.render_block(target_node, false, None, false);
        self.out.push_str("</blockquote>\n");
        self.transclude_depth -= 1;
        self.active_transclusions.remove(block_id);

        // The outer expansion includes its nested output and charges it once.
        let written = self.out.len() - self.transclusion_start;
        if written > self.transclusion_remaining {
            self.transclusion_remaining = 0;
            self.out.truncate(start);
            self.last_inline_char = last_inline_char;
            return false;
        }
        if self.transclude_depth == 0 {
            self.transclusion_remaining -= written;
        }
        self.last_inline_char = Some('\n');
        true
    }

    fn wikilink_url<'b>(&self, url: &'b str) -> &'b str {
        if self.bundle_note {
            url
        } else {
            url.trim_end_matches('\\')
        }
    }

    fn write_note_embed(&mut self, url: &str, summary: &str) {
        if self.bundle_note && (url.starts_with('#') || is_relative_bundle_target(url)) {
            self.write_embed_card("bundle-embed", &format!("wiki:{url}"), summary);
        } else {
            self.write_embed_card("note", url, summary);
        }
    }

    fn image_src(&self, url: &str, syntax: &str) -> String {
        if self.bundle_note && is_relative_bundle_target(url) {
            // Archive lookup owns percent decoding and path normalization.
            format!("{}{syntax}{url}", super::BUNDLE_IMAGE_PREFIX)
        } else {
            normalize_image_src(url)
        }
    }

    fn write_img_tag(
        &mut self,
        src: &str,
        alt: &str,
        width: Option<u32>,
        height: Option<u32>,
        title: &str,
    ) {
        self.out.push_str("<img src=\"");
        escape_html_attr(&mut self.out, src);
        self.out.push_str("\" alt=\"");
        escape_html_attr(&mut self.out, alt);
        self.out.push('"');
        if let Some(w) = width {
            self.out.push_str(" width=\"");
            self.out.push_str(&w.to_string());
            self.out.push('"');
        }
        if let Some(h) = height {
            self.out.push_str(" height=\"");
            self.out.push_str(&h.to_string());
            self.out.push('"');
        }
        if !title.is_empty() {
            self.out.push_str(" title=\"");
            escape_html_attr(&mut self.out, title);
            self.out.push('"');
        }
        self.out.push_str(" />");
        self.last_inline_char = Some(' ');
    }

    fn render_text_with_tags(&mut self, text: &str, detect_tags: bool) {
        if !detect_tags || !text.contains('#') {
            escape_html_text(&mut self.out, text);
            if let Some(last) = text.chars().next_back() {
                self.last_inline_char = Some(last);
            }
            return;
        }

        let bytes = text.as_bytes();
        let len = bytes.len();
        let mut cursor = 0usize;
        let mut i = 0usize;
        let mut prev_char = self.last_inline_char;

        while i < len {
            if bytes[i] == b'#' {
                let valid_boundary = match prev_char {
                    None => true,
                    Some(c) => {
                        c.is_whitespace()
                            || matches!(
                                c,
                                '(' | '['
                                    | '{'
                                    | ','
                                    | ';'
                                    | ':'
                                    | '"'
                                    | '\''
                                    | '«'
                                    | '—'
                                    | '–'
                                    | '·'
                                    | '>'
                            )
                    }
                };
                if valid_boundary {
                    if let Some((tag_body, end_pos)) = scan_obsidian_tag(text, i + 1) {
                        if i > cursor {
                            escape_html_text(&mut self.out, &text[cursor..i]);
                        }
                        self.out.push_str("<span data-frog-tag=\"");
                        escape_html_attr(&mut self.out, tag_body);
                        self.out.push_str("\">#");
                        escape_html_text(&mut self.out, tag_body);
                        self.out.push_str("</span>");
                        cursor = end_pos;
                        i = end_pos;
                        prev_char = tag_body.chars().next_back();
                        continue;
                    }
                }
            }
            let ch = text[i..].chars().next().unwrap();
            prev_char = Some(ch);
            i += ch.len_utf8();
        }

        if cursor < len {
            escape_html_text(&mut self.out, &text[cursor..]);
        }
        self.last_inline_char = prev_char;
    }
}

/// Scans an Obsidian tag body starting immediately after `#`.
///
/// Allows Unicode letters, digits, `_`, `-`, and `/`, rejects pure-numeric
/// tokens (like `#1984`), and forbids leading/trailing `/`.
fn scan_obsidian_tag(text: &str, start: usize) -> Option<(&str, usize)> {
    let mut end = start;
    for (rel, ch) in text[start..].char_indices() {
        if ch.is_alphabetic() || ch.is_numeric() || matches!(ch, '_' | '-' | '/') {
            end = start + rel + ch.len_utf8();
        } else {
            break;
        }
    }
    if end == start {
        return None;
    }
    let mut body = &text[start..end];
    // Trim trailing slashes so `#foo/` does not produce an invalid trailing slash.
    while body.ends_with('/') {
        body = &body[..body.len() - 1];
    }
    if body.is_empty() || body.starts_with('/') || body.contains("//") {
        return None;
    }
    // Reject pure-numeric tags like `#1984` (Obsidian requires at least one non-number char: letter or `_`).
    if !body.chars().any(|c| c.is_alphabetic() || c == '_') {
        return None;
    }
    let final_end = start + body.len();
    Some((body, final_end))
}

/// Inspects the first text node of a `Highlight` to detect Obsidian colored circle markers:
/// `==🔴Red==`, `==🟠Orange==`, `==🟡Yellow==`, `==🟢Green==`, `==🔵Blue==`, `==🟣Purple==`.
fn detect_highlight_color<'a>(highlight: Node<'a>) -> (&'static str, Option<usize>, usize) {
    let mut current = highlight.first_child();
    while let Some(node) = current {
        match &node.data().value {
            NodeValue::Text(t) => {
                let Some(first_ch) = t.chars().next() else {
                    return ("default", None, 0);
                };
                let color = match first_ch {
                    '🔴' => "red",
                    '🟠' => "orange",
                    '🟡' => "yellow",
                    '🟢' => "green",
                    '🔵' => "blue",
                    '🟣' => "purple",
                    _ => return ("default", None, 0),
                };
                return (color, Some(node_key(node)), first_ch.len_utf8());
            }
            NodeValue::Strong(_) | NodeValue::Emph(_) | NodeValue::Strikethrough(_) => {
                current = node.first_child();
            }
            _ => return ("default", None, 0),
        }
    }
    ("default", None, 0)
}

fn safe_footnote_id(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for ch in raw.chars() {
        if ch.is_ascii_alphanumeric() || matches!(ch, '-' | '_') {
            out.push(ch.to_ascii_lowercase());
        } else if ch.is_alphanumeric() {
            for lc in ch.to_lowercase() {
                out.push(lc);
            }
        } else {
            out.push('-');
        }
    }
    if out.is_empty() {
        "note".to_owned()
    } else {
        out
    }
}

/// Parses Obsidian image dimensions from Markdown alt text:
/// `"Alt|140"` -> `("Alt", Some(140), None)`,
/// `"Alt|180x90"` -> `("Alt", Some(180), Some(90))`.
fn parse_obsidian_alt_dimensions(raw_alt: &str) -> (String, Option<u32>, Option<u32>) {
    if let Some((left, right)) = raw_alt.rsplit_once('|') {
        if let Some((w, h)) = parse_dimension_spec(right.trim()) {
            return (left.trim().to_owned(), Some(w), h);
        }
    }
    if let Some((w, h)) = parse_dimension_spec(raw_alt.trim()) {
        return (String::new(), Some(w), h);
    }
    (raw_alt.to_owned(), None, None)
}

/// Parses Obsidian wikilink image suffix (`|120`, `|180x90`, `|Alt|120`, `|Alt`).
fn parse_wikilink_image_suffix(suffix: &str) -> (Option<String>, Option<u32>, Option<u32>) {
    let trimmed = suffix.trim();
    if let Some((w, h)) = parse_dimension_spec(trimmed) {
        return (None, Some(w), h);
    }
    if let Some((left, right)) = trimmed.rsplit_once('|') {
        if let Some((w, h)) = parse_dimension_spec(right.trim()) {
            let alt = left.trim();
            return ((!alt.is_empty()).then(|| alt.to_owned()), Some(w), h);
        }
    }
    (
        (!trimmed.is_empty()).then(|| trimmed.to_owned()),
        None,
        None,
    )
}

fn parse_dimension_spec(spec: &str) -> Option<(u32, Option<u32>)> {
    if spec.is_empty() {
        return None;
    }
    if let Some((w_str, h_str)) = spec.split_once(['x', 'X']) {
        let w = w_str.parse::<u32>().ok()?;
        let h = h_str.parse::<u32>().ok()?;
        if w > 0 && h > 0 {
            return Some((w, Some(h)));
        }
        return None;
    }
    let w = spec.parse::<u32>().ok()?;
    (w > 0).then_some((w, None))
}

fn normalize_image_src(raw_url: &str) -> String {
    let safe = sanitize_url(raw_url);
    if safe.is_empty() {
        return safe;
    }
    // Keep remote URLs (http/https/data) as-is; percent-decode local relative paths
    // so Unicode filenames like `assets/Тест%20image.png` resolve cleanly.
    let lower = safe.to_ascii_lowercase();
    if lower.starts_with("http://") || lower.starts_with("https://") || lower.starts_with("data:") {
        return safe;
    }
    percent_decode_utf8(&safe)
}

fn is_relative_bundle_target(url: &str) -> bool {
    !url.is_empty()
        && !url.starts_with(['/', '\\', '#', '?'])
        && !url.chars().any(char::is_control)
        && !url
            .split(['/', '#', '?'])
            .next()
            .is_some_and(|part| part.contains(':'))
}

pub(crate) fn percent_decode_utf8(input: &str) -> String {
    if !input.contains('%') {
        return input.to_owned();
    }
    let bytes = input.as_bytes();
    let mut out = String::with_capacity(input.len());
    let mut i = 0usize;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            let mut decoded = Vec::new();
            let mut j = i;
            while j + 2 < bytes.len() && bytes[j] == b'%' {
                let (Some(hi), Some(lo)) = (hex_nibble(bytes[j + 1]), hex_nibble(bytes[j + 2]))
                else {
                    break;
                };
                decoded.push((hi << 4) | lo);
                j += 3;
            }
            if !decoded.is_empty() {
                out.push_str(&String::from_utf8_lossy(&decoded));
                i = j;
                continue;
            }
        }
        let ch = input[i..].chars().next().unwrap();
        out.push(ch);
        i += ch.len_utf8();
    }
    out
}

#[inline]
fn hex_nibble(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

fn path_extension_lower(url: &str) -> Option<String> {
    let path_part = url.split(['#', '?']).next().unwrap_or(url).trim();
    let filename = path_part.rsplit('/').next().unwrap_or(path_part);
    let (_, ext) = filename.rsplit_once('.')?;
    Some(ext.to_ascii_lowercase())
}

fn is_image_path(url: &str, bundle_note: bool) -> bool {
    match path_extension_lower(url).as_deref() {
        Some("png" | "jpg" | "jpeg" | "gif" | "webp" | "svg" | "avif" | "bmp" | "ico") => true,
        Some("jpe" | "heic" | "heif") => bundle_note,
        _ => false,
    }
}

fn classify_embed_kind(url: &str) -> &'static str {
    match path_extension_lower(url).as_deref() {
        Some("pdf") => "pdf",
        Some("mp3" | "wav" | "ogg" | "m4a" | "flac" | "aac" | "opus" | "3gp") => "audio",
        Some("mp4" | "mov" | "mkv" | "avi" | "ogv" | "m4v" | "webm") => "video",
        Some("canvas") => "canvas",
        Some("base") => "base",
        _ => "note",
    }
}

fn is_youtube_url(url: &str) -> bool {
    let lower = url.trim().to_ascii_lowercase();
    lower.starts_with("https://www.youtube.com/")
        || lower.starts_with("http://www.youtube.com/")
        || lower.starts_with("https://youtube.com/")
        || lower.starts_with("http://youtube.com/")
        || lower.starts_with("https://youtu.be/")
        || lower.starts_with("http://youtu.be/")
        || lower.starts_with("https://m.youtube.com/")
}

fn try_parse_iframe_embed(raw_html: &str) -> Option<(String, String)> {
    let trimmed = raw_html.trim();
    let lower = trimmed.to_ascii_lowercase();
    if !lower.starts_with("<iframe") {
        return None;
    }
    let raw_src = extract_html_attr(trimmed, "src").unwrap_or_default();
    let safe_src = sanitize_url(&raw_src);
    if safe_src.is_empty() {
        return None;
    }
    let title = extract_html_attr(trimmed, "title").unwrap_or_default();
    let summary = if !title.trim().is_empty() {
        title.trim().to_owned()
    } else {
        safe_src.clone()
    };
    Some((safe_src, summary))
}

fn default_wikilink_display(url: &str) -> String {
    if let Some(after) = url.strip_prefix("#^") {
        return format!("^{after}");
    }
    if let Some(after) = url.strip_prefix('#') {
        return after.to_owned();
    }
    url.to_owned()
}

fn default_embed_summary(kind: &str, url: &str) -> String {
    let clean = percent_decode_utf8(url);
    match kind {
        "pdf" => format!("PDF: {clean}"),
        "audio" => format!("Audio: {clean}"),
        "video" => format!("Video: {clean}"),
        "canvas" => format!("Canvas: {clean}"),
        "base" => format!("Base: {clean}"),
        _ => clean,
    }
}

fn filename_stem(path: &str) -> String {
    let base = path.split(['#', '?']).next().unwrap_or(path);
    let file = base.rsplit('/').next().unwrap_or(base);
    file.rsplit_once('.')
        .map_or(file, |(stem, _)| stem)
        .to_owned()
}

fn first_non_empty_line(s: &str) -> Option<&str> {
    s.lines().map(str::trim).find(|l| !l.is_empty())
}

fn extract_base_summary(literal: &str) -> String {
    // Prefer a view `name:` field if present in the YAML base block.
    for line in literal.lines() {
        let trimmed = line.trim();
        let key_line = trimmed.strip_prefix("- ").unwrap_or(trimmed);
        if let Some(rest) = key_line.strip_prefix("name:") {
            let name = rest.trim().trim_matches(['"', '\'']);
            if !name.is_empty() {
                return name.to_owned();
            }
        }
    }
    first_non_empty_line(literal)
        .unwrap_or("Database view")
        .to_owned()
}

/// Maps all 13 canonical Obsidian callout types + aliases across major world languages
/// (case-insensitive) to their canonical type string matching
/// `Theme.kt::canonicalMarkdownCalloutType`.
pub(crate) fn canonical_callout_type(raw: &str) -> &'static str {
    match raw.trim().to_lowercase().as_str() {
        "abstract" | "summary" | "tldr" | "резюме" | "підсумок" | "итог" | "podsumowanie"
        | "zusammenfassung" | "résumé" | "resumen" | "resumo" | "riassunto" | "özet" | "摘要"
        | "总结" | "總結" | "要約" | "まとめ" | "요약" | "ملخص" => "abstract",

        "info"
        | "інфо"
        | "інформація"
        | "инфо"
        | "информация"
        | "informacja"
        | "information"
        | "información"
        | "informação"
        | "informazione"
        | "bilgi"
        | "信息"
        | "資訊"
        | "情報"
        | "정보"
        | "معلومات" => "info",

        "todo" | "завдання" | "задача" | "zadanie" | "aufgabe" | "tâche" | "tarea" | "tarefa"
        | "待办" | "待辦" | "할일" => "todo",

        "tip" | "hint" | "important" | "порада" | "совет" | "важливо" | "важно" | "wskazówka"
        | "porada" | "ważne" | "tipp" | "wichtig" | "astuce" | "conseil" | "consejo"
        | "importante" | "dica" | "consiglio" | "suggerimento" | "ipucu" | "önemli" | "提示"
        | "技巧" | "重要" | "ヒント" | "팁" | "중요" | "نصيحة" | "مهم" => "tip",

        "success" | "check" | "done" | "успіх" | "успех" | "готово" | "sukces" | "gotowe"
        | "erfolg" | "erledigt" | "succès" | "terminé" | "éxito" | "hecho" | "sucesso"
        | "concluído" | "successo" | "fatto" | "başarı" | "成功" | "完成" | "完了" | "성공"
        | "완료" | "نجاح" => "success",

        "question" | "help" | "faq" | "питання" | "вопрос" | "допомога" | "помощь" | "pytanie"
        | "pomoc" | "frage" | "hilfe" | "aide" | "pregunta" | "ayuda" | "pergunta" | "ajuda"
        | "domanda" | "aiuto" | "soru" | "yardım" | "问题" | "問題" | "帮助" | "幫助" | "質問"
        | "ヘルプ" | "질문" | "도움말" | "سؤال" | "مساعدة" => "question",

        "warning"
        | "caution"
        | "attention"
        | "увага"
        | "попередження"
        | "внимание"
        | "предупреждение"
        | "uwaga"
        | "ostrzeżenie"
        | "achtung"
        | "warnung"
        | "vorsicht"
        | "avertissement"
        | "atención"
        | "advertencia"
        | "aviso"
        | "atenção"
        | "attenzione"
        | "avvertenza"
        | "dikkat"
        | "uyarı"
        | "注意"
        | "警告"
        | "주의"
        | "경고"
        | "تحذير"
        | "تنبيه" => "warning",

        "failure" | "fail" | "missing" | "помилка" | "неудача" | "échec" | "fallo" | "falha"
        | "失败" | "失敗" | "실패" | "فشل" => "failure",

        "danger"
        | "error"
        | "небезпека"
        | "небезпечно"
        | "опасность"
        | "опасно"
        | "ошибка"
        | "błąd"
        | "niebezpieczeństwo"
        | "fehler"
        | "gefahr"
        | "erreur"
        | "peligro"
        | "erro"
        | "perigo"
        | "errore"
        | "pericolo"
        | "hata"
        | "tehlike"
        | "错误"
        | "錯誤"
        | "危险"
        | "危險"
        | "エラー"
        | "危険"
        | "오류"
        | "위험"
        | "خطأ"
        | "خطر" => "danger",

        "bug" | "баг" => "bug",

        "example" | "приклад" | "пример" | "przykład" | "beispiel" | "exemple" | "ejemplo"
        | "exemplo" | "esempio" | "örnek" | "示例" | "例子" | "例" | "예시" | "예제" | "مثال" => {
            "example"
        }

        "quote" | "cite" | "цитата" | "cytat" | "zitat" | "citation" | "cita" | "citação"
        | "citazione" | "alıntı" | "引用" | "인용" | "اقتباس" => "quote",

        _ => "note",
    }
}

/// Formats the default title for a callout whose explicit title was omitted
/// (e.g., `"note"` -> `"Note"`, `"TIP"` -> `"Tip"`, `"примітка"` -> `"Примітка"`).
fn default_callout_title(raw_type: &str) -> String {
    let lower = raw_type.trim().to_lowercase();
    let mut chars = lower.chars();
    match chars.next() {
        Some(first) => {
            let mut out = String::with_capacity(lower.len());
            for up in first.to_uppercase() {
                out.push(up);
            }
            out.push_str(chars.as_str());
            out
        }
        None => "Note".to_owned(),
    }
}

/// Parses an Obsidian callout header prefix `[!type][+-]?[ \t]*` from the first
/// text node of a blockquote's leading paragraph.
fn parse_callout_marker<'a>(
    first_text: &'a str,
    next_sibling: Option<Node<'_>>,
) -> Option<(String, &'static str, &'a str)> {
    let after_open = first_text.strip_prefix("[!")?;
    let close_pos = after_open.find(']')?;
    let raw_type = &after_open[..close_pos];
    if raw_type.is_empty()
        || !raw_type.chars().any(char::is_alphanumeric)
        || !raw_type.chars().all(|c| {
            !c.is_whitespace()
                && !c.is_control()
                && !matches!(
                    c,
                    '[' | ']'
                        | '('
                        | ')'
                        | '{'
                        | '}'
                        | '<'
                        | '>'
                        | '"'
                        | '\''
                        | '`'
                        | '\\'
                        | '|'
                        | '/'
                )
        })
    {
        return None;
    }

    let after_close = &after_open[close_pos + 1..];
    let (fold_attr, rest) = if let Some(r) = after_close.strip_prefix('-') {
        ("folded", r)
    } else if let Some(r) = after_close.strip_prefix('+') {
        ("expanded", r)
    } else {
        ("none", after_close)
    };

    if rest.is_empty() {
        let valid_eol = next_sibling.is_none_or(|n| {
            matches!(
                n.data().value,
                NodeValue::SoftBreak
                    | NodeValue::LineBreak
                    | NodeValue::BlockId(_)
                    | NodeValue::CommentInline(_)
            )
        });
        if !valid_eol {
            return None;
        }
        return Some((raw_type.to_owned(), fold_attr, ""));
    }

    if !rest.starts_with([' ', '\t']) {
        return None;
    }

    let title_prefix = rest.trim_start_matches([' ', '\t']);
    Some((raw_type.to_owned(), fold_attr, title_prefix))
}

#[cfg(test)]
mod tests {
    use std::collections::{HashMap, HashSet};

    use crate::frb_model::{
        FrbContentElement, FrbMarkdownBoxKind, FrbTextAnnotation, MARKDOWN_SYNTAX_TAG,
    };
    use crate::text_book::{parse_markdown_book_content, MarkdownParseOutcome};

    fn parse_book(md: &str) -> crate::frb_model::FrbBookContent {
        match parse_markdown_book_content(md.as_bytes()) {
            MarkdownParseOutcome::Ok(book) => *book,
            MarkdownParseOutcome::Fallback => panic!("unexpected Fallback"),
            MarkdownParseOutcome::Err(e) => panic!("unexpected Err: {e}"),
        }
    }

    fn utf16_slice(s: &str, start: i32, end: i32) -> String {
        let units: Vec<u16> = s
            .encode_utf16()
            .skip(start as usize)
            .take((end - start) as usize)
            .collect();
        String::from_utf16_lossy(&units)
    }

    #[test]
    fn blocks_embedded_in_one_another_do_not_multiply_without_end() {
        let mut md = format!("{} ^b0\n\n", "word ".repeat(200));
        for level in 1..5 {
            md += &format!(
                "{} ^b{level}\n\n",
                format!("![[#^b{}]] ", level - 1).repeat(40)
            );
        }
        let html = crate::markdown::render_markdown_html(&md).unwrap();
        assert!(
            html.len() < 4 * super::MAX_LOCAL_TRANSCLUSION_BYTES,
            "{}",
            html.len()
        );
        assert!(html.contains("data-frog-transclusion"));
    }

    #[test]
    fn bundle_note_bounds_total_local_transclusion_output() {
        let body = "text ".repeat(super::MAX_BUNDLE_LOCAL_TRANSCLUSION_BYTES / 20);
        let md = format!("{body}^block\n\n{}", "![[#^block]]\n\n".repeat(6));
        const TRANSCLUSION: &str = "data-frog-transclusion=\"1\"";
        const FALLBACK: &str = "data-frog-embed-kind=\"note\"";

        let bundle = crate::markdown::render_markdown(&md, true).unwrap();
        assert_eq!(bundle.matches(TRANSCLUSION).count(), 3);
        assert_eq!(bundle.matches(FALLBACK).count(), 3);
        let standalone = crate::markdown::render_markdown_html(&md).unwrap();
        assert_eq!(standalone.matches(TRANSCLUSION).count(), 6);
        assert_eq!(standalone.matches(FALLBACK).count(), 0);
    }

    #[test]
    fn callouts_all_13_canonical_14_aliases_case_unknown_and_defaults() {
        let cases: &[(&str, &str)] = &[
            ("note", "note"),
            ("abstract", "abstract"),
            ("summary", "abstract"),
            ("tldr", "abstract"),
            ("info", "info"),
            ("todo", "todo"),
            ("tip", "tip"),
            ("hint", "tip"),
            ("important", "tip"),
            ("success", "success"),
            ("check", "success"),
            ("done", "success"),
            ("question", "question"),
            ("help", "question"),
            ("faq", "question"),
            ("warning", "warning"),
            ("caution", "warning"),
            ("attention", "warning"),
            ("failure", "failure"),
            ("fail", "failure"),
            ("missing", "failure"),
            ("danger", "danger"),
            ("error", "danger"),
            ("bug", "bug"),
            ("example", "example"),
            ("quote", "quote"),
            ("cite", "quote"),
            ("TIP", "tip"),
            ("WaRnInG", "warning"),
            ("TLDR", "abstract"),
            ("frog-unknown", "note"),
        ];

        let mut md = String::new();
        for (raw, _) in cases {
            md.push_str(&format!(
                "> [!{raw}] Title for {raw}\n> Body for {raw}.\n\n"
            ));
        }
        // Omitted title defaults + unknown omitted title
        md.push_str("> [!note]\n> Default note title.\n\n");
        md.push_str("> [!frog-unknown]\n> Default unknown title.\n\n");

        let book = parse_book(&md);
        let ch = &book.chapters[0];
        let callouts: Vec<_> = ch
            .publisher_boxes
            .iter()
            .filter(|b| {
                b.box_meta
                    .as_ref()
                    .is_some_and(|m| m.kind == FrbMarkdownBoxKind::Callout)
            })
            .collect();
        assert_eq!(callouts.len(), cases.len() + 2);

        for (idx, (raw, expected_canonical)) in cases.iter().enumerate() {
            let span = callouts[idx];
            let meta = span.box_meta.as_ref().unwrap();
            assert_eq!(
                meta.callout_type.as_deref(),
                Some(*expected_canonical),
                "raw={raw}"
            );
            assert!(!meta.collapsible);
            assert!(!meta.default_folded);
            assert_eq!(
                meta.title.as_ref().map(|t| t.text.as_str()),
                Some(format!("Title for {raw}").as_str())
            );
            // Shared header convention: elements[start_element] is header, start+1..end is body.
            assert_eq!(span.end_element_exclusive, span.start_element + 2);
            let FrbContentElement::Paragraph { text: hdr, .. } =
                &ch.elements[span.start_element as usize]
            else {
                panic!("expected header paragraph at start_element");
            };
            assert_eq!(hdr.text, format!("Title for {raw}"));
        }

        let default_note = callouts[cases.len()].box_meta.as_ref().unwrap();
        assert_eq!(default_note.callout_type.as_deref(), Some("note"));
        assert_eq!(default_note.title.as_ref().unwrap().text, "Note");

        let default_unknown = callouts[cases.len() + 1].box_meta.as_ref().unwrap();
        assert_eq!(default_unknown.callout_type.as_deref(), Some("note"));
        assert_eq!(default_unknown.title.as_ref().unwrap().text, "Frog-unknown");
    }

    #[test]
    fn stage2_unicode_multilingual_callouts_parse_and_preserve_title() {
        let md = concat!(
            "> [!Примітка]\n",
            "> До військових звань додаються слова.\n\n",
            "> [!УВАГА]- Згорнуте попередження\n",
            "> Деталі.\n\n",
            "> [!Achtung]\n",
            "> Deutsch.\n\n",
            "> [!Consejo]\n",
            "> Español.\n\n",
            "> [!注意]\n",
            "> 中文/日本語.\n\n",
            "> [!질문]\n",
            "> 한국어.\n\n",
            "> [!تحذير]\n",
            "> العربية.\n\n",
            "> [!Кастомний-Блок]\n",
            "> Текст.\n",
        );
        let book = parse_book(md);
        let ch = &book.chapters[0];
        let callouts: Vec<_> = ch
            .publisher_boxes
            .iter()
            .filter_map(|b| b.box_meta.as_ref())
            .filter(|m| m.kind == FrbMarkdownBoxKind::Callout)
            .collect();
        assert_eq!(
            callouts.len(),
            8,
            "expected 8 multilingual callouts: {callouts:?}"
        );

        assert_eq!(callouts[0].callout_type.as_deref(), Some("note"));
        assert_eq!(callouts[0].title.as_ref().unwrap().text, "Примітка");

        assert_eq!(callouts[1].callout_type.as_deref(), Some("warning"));
        assert_eq!(
            callouts[1].title.as_ref().unwrap().text,
            "Згорнуте попередження"
        );
        assert!(callouts[1].collapsible);
        assert!(callouts[1].default_folded);

        assert_eq!(callouts[2].callout_type.as_deref(), Some("warning"));
        assert_eq!(callouts[2].title.as_ref().unwrap().text, "Achtung");

        assert_eq!(callouts[3].callout_type.as_deref(), Some("tip"));
        assert_eq!(callouts[3].title.as_ref().unwrap().text, "Consejo");

        assert_eq!(callouts[4].callout_type.as_deref(), Some("warning"));
        assert_eq!(callouts[4].title.as_ref().unwrap().text, "注意");

        assert_eq!(callouts[5].callout_type.as_deref(), Some("question"));
        assert_eq!(callouts[5].title.as_ref().unwrap().text, "질문");

        assert_eq!(callouts[6].callout_type.as_deref(), Some("warning"));
        assert_eq!(callouts[6].title.as_ref().unwrap().text, "تحذير");

        assert_eq!(callouts[7].callout_type.as_deref(), Some("note"));
        assert_eq!(callouts[7].title.as_ref().unwrap().text, "Кастомний-блок");
    }

    #[test]
    fn callouts_folding_title_only_formatted_title_3_levels_nested_and_inside_list() {
        let md = concat!(
            "> [!tip] Только заголовок, без тела\n\n",
            "> [!question]- Folded by default\n",
            "> Скрытый ответ.\n\n",
            "> [!success]+ Expanded by default\n",
            "> Открытый текст.\n\n",
            "> [!info] **Форматированный** заголовок с `кодом`\n",
            "> Абзац с ==выделением==.\n",
            ">\n",
            "> > [!tip]- Вложенный сворачиваемый callout\n",
            "> > Второй уровень.\n",
            "> >\n",
            "> > > [!example] Третий уровень\n",
            "> > > Глубокая вложенность.\n\n",
            "- **Список с callout**\n",
            "  > [!tip]\n",
            "  > Callout внутри списка.\n",
            "  >\n",
            "  > - [ ] Вложенный чекбокс.\n",
        );

        let book = parse_book(md);
        let ch = &book.chapters[0];
        let callouts: Vec<_> = ch
            .publisher_boxes
            .iter()
            .filter(|b| {
                b.box_meta
                    .as_ref()
                    .is_some_and(|m| m.kind == FrbMarkdownBoxKind::Callout)
            })
            .collect();

        // 1. Title-only callout: end_element_exclusive == start_element + 1, no crash.
        let title_only = callouts
            .iter()
            .find(|b| {
                b.box_meta
                    .as_ref()
                    .and_then(|m| m.title.as_ref())
                    .is_some_and(|t| t.text == "Только заголовок, без тела")
            })
            .expect("missing title-only callout");
        assert_eq!(
            title_only.end_element_exclusive,
            title_only.start_element + 1
        );

        // 2. Folded `-` vs expanded `+`
        let folded = callouts
            .iter()
            .find(|b| {
                b.box_meta
                    .as_ref()
                    .and_then(|m| m.title.as_ref())
                    .is_some_and(|t| t.text == "Folded by default")
            })
            .expect("missing folded callout");
        let fmeta = folded.box_meta.as_ref().unwrap();
        assert!(fmeta.collapsible);
        assert!(fmeta.default_folded);

        let expanded = callouts
            .iter()
            .find(|b| {
                b.box_meta
                    .as_ref()
                    .and_then(|m| m.title.as_ref())
                    .is_some_and(|t| t.text == "Expanded by default")
            })
            .expect("missing expanded callout");
        let emeta = expanded.box_meta.as_ref().unwrap();
        assert!(emeta.collapsible);
        assert!(!emeta.default_folded);

        // 3. Formatted title + 3-level nesting parent_id chain
        let outer = callouts
            .iter()
            .find(|b| {
                b.box_meta
                    .as_ref()
                    .and_then(|m| m.title.as_ref())
                    .is_some_and(|t| t.text == "Форматированный заголовок с кодом")
            })
            .expect("missing outer formatted callout");
        let outer_title = outer.box_meta.as_ref().unwrap().title.as_ref().unwrap();
        assert!(
            outer_title.ranges.iter().any(|r| matches!(
                r.annotation,
                FrbTextAnnotation::Span(ref s) if s.weight == Some(700)
            )),
            "expected bold span in formatted callout title: {:?}",
            outer_title.ranges
        );
        assert!(
            outer_title.ranges.iter().any(|r| matches!(
                r.annotation,
                FrbTextAnnotation::Span(ref s) if s.family.as_deref() == Some("mono")
            )),
            "expected mono span in formatted callout title: {:?}",
            outer_title.ranges
        );

        let mid = callouts
            .iter()
            .find(|b| {
                b.box_meta
                    .as_ref()
                    .and_then(|m| m.title.as_ref())
                    .is_some_and(|t| t.text == "Вложенный сворачиваемый callout")
            })
            .expect("missing level-2 callout");
        let inner = callouts
            .iter()
            .find(|b| {
                b.box_meta
                    .as_ref()
                    .and_then(|m| m.title.as_ref())
                    .is_some_and(|t| t.text == "Третий уровень")
            })
            .expect("missing level-3 callout");
        assert_eq!(mid.parent_id.as_deref(), Some(outer.id.as_str()));
        assert_eq!(inner.parent_id.as_deref(), Some(mid.id.as_str()));
        assert!(mid.box_meta.as_ref().unwrap().default_folded);
        assert!(outer.start_element < mid.start_element);
        assert!(mid.start_element < inner.start_element);
        assert!(inner.end_element_exclusive <= mid.end_element_exclusive);
        assert!(mid.end_element_exclusive <= outer.end_element_exclusive);

        // 4. Callout inside list item
        let in_list = callouts
            .iter()
            .find(|b| {
                b.box_meta
                    .as_ref()
                    .and_then(|m| m.title.as_ref())
                    .is_some_and(|t| t.text == "Tip")
            })
            .expect("missing callout inside list item");
        assert!(in_list.end_element_exclusive >= in_list.start_element + 3);
    }

    #[test]
    fn details_code_blocks_syntax_highlighting_and_wide_tables() {
        let md = concat!(
            "<details><summary>Click <strong>bold</strong></summary><p>Hidden body.</p></details>\n\n",
            "<details open><summary>Open summary</summary><p>Visible body.</p></details>\n\n",
            "```kotlin\n",
            "fun greet(name: String): String = \"Hello, $name!\"\n",
            "```\n\n",
            "```diff\n",
            "@@ -1,2 +1,2 @@\n",
            "- old line\n",
            "+ new line\n",
            " unchanged\n",
            "```\n\n",
            "```unknown-language-frog\n",
            "    indented unknown <tag & value>\n",
            "```\n\n",
            "| C1 | C2 | C3 | C4 | C5 | C6 |\n",
            "| --- | --- | --- | --- | --- | --- |\n",
            "| a | b | c | d | e | f |\n",
        );

        let book = parse_book(md);
        let ch = &book.chapters[0];

        // Details boxes
        let details: Vec<_> = ch
            .publisher_boxes
            .iter()
            .filter(|b| {
                b.box_meta
                    .as_ref()
                    .is_some_and(|m| m.kind == FrbMarkdownBoxKind::Details)
            })
            .collect();
        assert_eq!(details.len(), 2);
        let d_closed = details[0];
        let dm0 = d_closed.box_meta.as_ref().unwrap();
        assert!(dm0.collapsible);
        assert!(dm0.default_folded);
        assert_eq!(dm0.title.as_ref().unwrap().text, "Click bold");
        assert!(dm0.title.as_ref().unwrap().ranges.iter().any(|r| matches!(
            r.annotation,
            FrbTextAnnotation::Span(ref s) if s.weight == Some(700)
        )));
        // Header at start_element, body at start_element + 1 (summary NOT duplicated!)
        assert_eq!(d_closed.end_element_exclusive, d_closed.start_element + 2);
        let FrbContentElement::Paragraph { text: d_body, .. } =
            &ch.elements[(d_closed.start_element + 1) as usize]
        else {
            panic!("expected details body paragraph");
        };
        assert_eq!(d_body.text, "Hidden body.");

        let dm1 = details[1].box_meta.as_ref().unwrap();
        assert!(dm1.collapsible);
        assert!(!dm1.default_folded);
        assert_eq!(dm1.title.as_ref().unwrap().text, "Open summary");

        // Code blocks
        let code_boxes: Vec<_> = ch
            .publisher_boxes
            .iter()
            .filter(|b| {
                b.box_meta
                    .as_ref()
                    .is_some_and(|m| m.kind == FrbMarkdownBoxKind::CodeBlock)
            })
            .collect();
        assert_eq!(code_boxes.len(), 3);

        let kt_meta = code_boxes[0].box_meta.as_ref().unwrap();
        assert_eq!(kt_meta.code_language.as_deref(), Some("kotlin"));
        assert_eq!(
            kt_meta.raw_copy_text.as_deref(),
            Some("fun greet(name: String): String = \"Hello, $name!\"")
        );
        let FrbContentElement::Paragraph {
            text: kt_text,
            block: kt_block,
            ..
        } = &ch.elements[code_boxes[0].start_element as usize]
        else {
            panic!("expected code paragraph");
        };
        assert_eq!(
            kt_block.as_ref().and_then(|b| b.font_family.as_deref()),
            Some("monospace")
        );
        let kt_tokens: Vec<(&str, String)> = kt_text
            .ranges
            .iter()
            .filter(|r| r.tag == MARKDOWN_SYNTAX_TAG)
            .filter_map(|r| match &r.annotation {
                FrbTextAnnotation::String(role) => {
                    Some((role.as_str(), utf16_slice(&kt_text.text, r.start, r.end)))
                }
                _ => None,
            })
            .collect();
        assert!(
            kt_tokens.contains(&("kw", "fun".to_owned())),
            "kt_tokens={kt_tokens:?}"
        );
        assert!(kt_tokens.contains(&("fn", "greet".to_owned())));
        assert!(kt_tokens.contains(&("type", "String".to_owned())));
        assert!(kt_tokens.contains(&("str", "\"Hello, $name!\"".to_owned())));

        let FrbContentElement::Paragraph {
            text: diff_text, ..
        } = &ch.elements[code_boxes[1].start_element as usize]
        else {
            panic!("expected diff paragraph");
        };
        let diff_tokens: Vec<(&str, String)> = diff_text
            .ranges
            .iter()
            .filter(|r| r.tag == MARKDOWN_SYNTAX_TAG)
            .filter_map(|r| match &r.annotation {
                FrbTextAnnotation::String(role) => {
                    Some((role.as_str(), utf16_slice(&diff_text.text, r.start, r.end)))
                }
                _ => None,
            })
            .collect();
        assert!(diff_tokens.contains(&("attr", "@@ -1,2 +1,2 @@".to_owned())));
        assert!(diff_tokens.contains(&("del", "- old line".to_owned())));
        assert!(diff_tokens.contains(&("add", "+ new line".to_owned())));

        let unk_meta = code_boxes[2].box_meta.as_ref().unwrap();
        assert_eq!(
            unk_meta.code_language.as_deref(),
            Some("unknown-language-frog")
        );
        assert_eq!(
            unk_meta.raw_copy_text.as_deref(),
            Some("    indented unknown <tag & value>")
        );

        // Wide table has allow_horizontal_scroll = true
        let tbl = ch
            .elements
            .iter()
            .find_map(|el| match el {
                FrbContentElement::Table(t) => Some(t),
                _ => None,
            })
            .expect("expected wide table");
        assert!(tbl.allow_horizontal_scroll);
    }

    #[test]
    fn full_obsidian_parity_test_md_stage2_end_to_end() {
        let fixture = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../../app/src/test/resources/markdown/Obsidian-Parity-Test.md");
        let bytes = std::fs::read(&fixture)
            .unwrap_or_else(|e| panic!("failed to read {}: {e}", fixture.display()));
        let MarkdownParseOutcome::Ok(book) = parse_markdown_book_content(&bytes) else {
            panic!("Obsidian-Parity-Test.md failed to parse");
        };
        let ch = &book.chapters[0];

        // 1. All 13 canonical callout types represented
        let callout_spans: Vec<_> = ch
            .publisher_boxes
            .iter()
            .filter(|b| {
                b.box_meta
                    .as_ref()
                    .is_some_and(|m| m.kind == FrbMarkdownBoxKind::Callout)
            })
            .collect();
        let canonical_seen: HashSet<&str> = callout_spans
            .iter()
            .filter_map(|b| b.box_meta.as_ref()?.callout_type.as_deref())
            .collect();
        for expected in [
            "note", "abstract", "info", "todo", "tip", "success", "question", "warning", "failure",
            "danger", "bug", "example", "quote",
        ] {
            assert!(
                canonical_seen.contains(expected),
                "missing canonical callout type {expected} in {canonical_seen:?}"
            );
        }
        assert!(callout_spans.iter().any(|b| {
            let m = b.box_meta.as_ref().unwrap();
            m.collapsible && m.default_folded
        }));
        assert!(callout_spans.iter().any(|b| {
            let m = b.box_meta.as_ref().unwrap();
            m.collapsible && !m.default_folded
        }));
        assert!(callout_spans
            .iter()
            .any(|b| b.end_element_exclusive == b.start_element + 1));

        // 3-level nested callout chain exists
        let by_id: HashMap<&str, &crate::frb_model::FrbPublisherBoxSpan> = ch
            .publisher_boxes
            .iter()
            .map(|b| (b.id.as_str(), b))
            .collect();
        let has_depth_3 = callout_spans.iter().any(|b| {
            let Some(p1) = b.parent_id.as_deref().and_then(|id| by_id.get(id)) else {
                return false;
            };
            p1.parent_id
                .as_deref()
                .and_then(|id| by_id.get(id))
                .is_some()
        });
        assert!(has_depth_3, "expected 3-level nested callout chain in §07");

        // 2. Both <details> (folded) and <details open> (expanded) present
        let details_spans: Vec<_> = ch
            .publisher_boxes
            .iter()
            .filter(|b| {
                b.box_meta
                    .as_ref()
                    .is_some_and(|m| m.kind == FrbMarkdownBoxKind::Details)
            })
            .collect();
        assert!(details_spans
            .iter()
            .any(|b| b.box_meta.as_ref().unwrap().default_folded));
        assert!(details_spans
            .iter()
            .any(|b| !b.box_meta.as_ref().unwrap().default_folded));

        // 3. CodeBlock boxes cover §09 languages + unknown + syntax annotations + raw_copy_text
        let code_spans: Vec<_> = ch
            .publisher_boxes
            .iter()
            .filter(|b| {
                b.box_meta
                    .as_ref()
                    .is_some_and(|m| m.kind == FrbMarkdownBoxKind::CodeBlock)
            })
            .collect();
        let langs: HashSet<&str> = code_spans
            .iter()
            .filter_map(|b| b.box_meta.as_ref()?.code_language.as_deref())
            .collect();
        for expected in [
            "kotlin",
            "python",
            "javascript",
            "json",
            "yaml",
            "html",
            "diff",
            "bash",
            "sql",
            "markdown",
            "unknown-language-frog",
        ] {
            assert!(
                langs.contains(expected),
                "missing code lang {expected} in {langs:?}"
            );
        }
        assert!(code_spans.iter().all(|b| {
            b.box_meta
                .as_ref()
                .and_then(|m| m.raw_copy_text.as_deref())
                .is_some_and(|s| !s.is_empty())
        }));
        let highlighted_code_count = code_spans
            .iter()
            .filter(|b| match &ch.elements[b.start_element as usize] {
                FrbContentElement::Paragraph { text, .. } => {
                    text.ranges.iter().any(|r| r.tag == MARKDOWN_SYNTAX_TAG)
                }
                _ => false,
            })
            .count();
        assert!(
            highlighted_code_count >= 10,
            "expected >=10 syntax-highlighted code blocks, got {highlighted_code_count}"
        );

        // 4. All Markdown tables have allow_horizontal_scroll == true
        let tables: Vec<_> = ch
            .elements
            .iter()
            .filter_map(|el| match el {
                FrbContentElement::Table(t) => Some(t),
                _ => None,
            })
            .collect();
        assert!(tables.len() >= 3);
        assert!(tables
            .iter()
            .any(|t| t.allow_horizontal_scroll && t.rows[0].cells.len() == 6));

        // 5. FRB rev 9 encoding succeeds cleanly
        let encoded = crate::frb_model::encode_book_content(&book);
        assert!(!encoded.is_empty());
    }
}
