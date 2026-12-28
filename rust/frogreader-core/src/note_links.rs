//! Decides which internal links of a book are footnotes.
//!
//! A single link rarely says that it is a footnote: converters write `<a href="ch2.xhtml#id40">[3]</a>`
//! with no semantics at all, and an index writes its page numbers in exactly the same way. What tells
//! them apart is the other end of the link. So every document is first reduced to a [`DocScan`] (its
//! text blocks, anchors and links), and a link is judged together with the place it leads to: does a
//! block start there, does it open with the same number, does it link back, how long is it, is it a
//! heading, a page mark, a line of a table of contents?
//!
//! The verdict for a link depends only on its own document and the target document. The opening page
//! of a book, which is parsed alone, therefore gets the same tags as the finished book.

use std::collections::{HashMap, HashSet};

use super::chapter_markup::{
    has_note_hint, java_is_whitespace, Document, Kind, ATTR_ANC_HAS_SUP, ATTR_EPUB_NOTEREF,
    ATTR_HAS_NOTE_HINT, ATTR_IS_SEMANTIC_NOTE_CONTAINER, ATTR_NOTE_COLLECTION_TOKEN,
    ATTR_ROLE_DOC_NOTEREF, ATTR_TYPE_IS_NOTE, SUBTREE_HAS_SUP, TAG_A, TAG_BR, TAG_HEADING, TAG_SUP,
};

/// A note whose evidence is only circumstantial may not be longer than this.
const MAX_PLAIN_NOTE_CHARS: u32 = 12_000;
/// Even a certain note is not a card any more when it is as long as a chapter.
const MAX_NOTE_CHARS: u32 = 80_000;
const MAX_PLAIN_NOTE_BLOCKS: u32 = 40;
const MAX_CONTINUATION_BLOCKS: u32 = 12;
const MAX_LEAD_SOURCE_CHARS: usize = 48;
const NO_CONTAINER: u32 = u32::MAX;

/// What a link is for the reader.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum NoteUse {
    /// An ordinary link: follow it.
    Plain,
    /// Ordinary words that lead to a note: keep the look of the text, open the card.
    Linked,
    /// A note mark such as `[3]` or `*`.
    Reference,
}

/// The text of a note, counted from the element that holds its anchor.
///
/// Both numbers count characters that [`counts`] accepts, so they mean the same in the markup and in
/// the mapped elements, whatever happened to white space in between.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) struct NoteSpan {
    /// Text of the same paragraph that comes before the note (notes separated by `<br>`).
    pub skip: u32,
    pub chars: u32,
}

/// True for characters that survive mapping unchanged and can therefore be counted on both sides.
pub(crate) fn counts(ch: char) -> bool {
    !java_is_whitespace(ch)
        && !matches!(
            ch,
            '\u{a0}'
                | '\u{ad}'
                | '\u{85}'
                | '\u{2007}'
                | '\u{202f}'
                | '\u{200b}'..='\u{200f}'
                | '\u{202a}'..='\u{202e}'
                | '\u{2060}'..='\u{2069}'
                | '\u{feff}'
                | '\u{fffc}'
        )
}

pub(crate) fn counted_chars(text: &str) -> u32 {
    text.chars().filter(|&ch| counts(ch)).count() as u32
}

// --------------------------------------------------------------------------- Markers

/// A note mark reduced to what identifies the note: `[3]`, `3.` and `³` are all `3`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub(crate) struct Marker {
    pub value: String,
    pub bracketed: bool,
}

fn superscript_digit(ch: char) -> Option<char> {
    Some(match ch {
        '⁰' => '0',
        '¹' => '1',
        '²' => '2',
        '³' => '3',
        '⁴'..='⁹' => char::from(b'4' + (ch as u32 - '⁴' as u32) as u8),
        _ => return None,
    })
}

fn decimal_digit(ch: char) -> Option<char> {
    if ch.is_ascii_digit() {
        return Some(ch);
    }
    let zero = match ch as u32 {
        0x0660..=0x0669 => 0x0660,
        0x06F0..=0x06F9 => 0x06F0,
        0x0966..=0x096F => 0x0966,
        0xFF10..=0xFF19 => 0xFF10,
        _ => return superscript_digit(ch),
    };
    char::from_digit(ch as u32 - zero, 10)
}

fn is_mark_symbol(ch: char) -> bool {
    matches!(
        ch,
        '*' | '†' | '‡' | '§' | '¶' | '#' | '∗' | '⁎' | '＊' | '※' | '•' | '◊'
    )
}

fn is_open_bracket(ch: char) -> bool {
    matches!(ch, '[' | '(' | '{' | '<' | '⟨' | '〈' | '［' | '（')
}

fn is_close_bracket(ch: char) -> bool {
    matches!(ch, ']' | ')' | '}' | '>' | '⟩' | '〉' | '］' | '）')
}

/// Reads one mark at the start of `text`: `12`, `12a`, `1.4`, `**`, `iv`, `b`.
/// Returns its normalized value and the number of characters read.
fn read_mark(text: &[char]) -> Option<(String, usize)> {
    let first = *text.first()?;
    let mut value = String::new();
    let mut at = 0;
    if decimal_digit(first).is_some() {
        while let Some(digit) = text.get(at).copied().and_then(decimal_digit) {
            value.push(digit);
            at += 1;
        }
        if value.len() > 5 {
            return None;
        }
        let digits = value.trim_start_matches('0').to_owned();
        value = if digits.is_empty() {
            "0".to_owned()
        } else {
            digits
        };
        // `1.4` and `2-13`: the note's number within its chapter.
        if text.get(at).is_some_and(|ch| matches!(ch, '.' | '-'))
            && text
                .get(at + 1)
                .copied()
                .is_some_and(|ch| ch.is_ascii_digit())
        {
            value.push('.');
            at += 1;
            while let Some(digit) = text.get(at).copied().and_then(decimal_digit) {
                value.push(digit);
                at += 1;
            }
        }
        if let Some(letter) = text.get(at).copied().filter(|ch| ch.is_alphabetic()) {
            if !text.get(at + 1).is_some_and(|ch| ch.is_alphanumeric()) {
                value.extend(letter.to_lowercase());
                at += 1;
            }
        }
        return Some((value, at));
    }
    if is_mark_symbol(first) {
        while let Some(ch) = text.get(at).copied().filter(|&ch| is_mark_symbol(ch)) {
            value.push(match ch {
                '∗' | '⁎' | '＊' => '*',
                other => other,
            });
            at += 1;
        }
        return (at <= 6).then_some((value, at));
    }
    if first.is_alphabetic() {
        while let Some(ch) = text.get(at).copied().filter(|ch| ch.is_alphabetic()) {
            value.extend(ch.to_lowercase());
            at += 1;
        }
        let roman = at <= 7 && value.chars().all(|ch| "ivxlc".contains(ch));
        return (at <= 2 || roman).then_some((value, at));
    }
    None
}

/// `note 5`, `прим. 12`: the words in front of a mark.
fn skip_note_word(text: &[char]) -> usize {
    const WORDS: [&str; 16] = [
        "footnote",
        "endnote",
        "note",
        "fn",
        "nota",
        "anm",
        "примечание",
        "примеч",
        "прим",
        "сноска",
        "сн",
        "примітка",
        "прим",
        "виноска",
        "ref",
        "n",
    ];
    for word in WORDS {
        let len = word.chars().count();
        if text.len() <= len
            || !word
                .chars()
                .zip(text)
                .all(|(a, &b)| b.to_lowercase().eq(std::iter::once(a)))
            || text[len].is_alphabetic()
        {
            continue;
        }
        let mut at = len;
        while text
            .get(at)
            .is_some_and(|&ch| matches!(ch, '.' | '№' | ':') || !counts(ch))
        {
            at += 1;
        }
        if text.get(at).copied().and_then(decimal_digit).is_some() {
            return at;
        }
    }
    0
}

/// The mark a link consists of, or `None` when the link is made of ordinary words.
pub(crate) fn marker_of(text: &str) -> Option<Marker> {
    if text.len() > 160 {
        return None;
    }
    let chars: Vec<char> = text.trim_matches(|ch| !counts(ch)).chars().collect();
    let open = chars.iter().take_while(|&&ch| is_open_bracket(ch)).count();
    let close = chars
        .iter()
        .rev()
        .take_while(|&&ch| is_close_bracket(ch) || matches!(ch, '.' | ',' | ':' | ';'))
        .count();
    if open + close >= chars.len() {
        return None;
    }
    let mut core = &chars[open..chars.len() - close];
    while core.first().is_some_and(|&ch| !counts(ch)) {
        core = &core[1..];
    }
    while core.last().is_some_and(|&ch| !counts(ch)) {
        core = &core[..core.len() - 1];
    }
    core = &core[skip_note_word(core)..];
    let (value, read) = read_mark(core)?;
    (read == core.len()).then_some(Marker {
        value,
        bracketed: open > 0,
    })
}

/// The mark a block opens with (`3`, `[3]`, `3. `, `* `) and how many counted characters it takes.
fn lead_mark(text: &str) -> Option<(String, u32)> {
    let chars: Vec<char> = text.chars().collect();
    let mut at = chars.iter().take_while(|&&ch| !counts(ch)).count();
    let open = chars[at..]
        .iter()
        .take_while(|&&ch| is_open_bracket(ch))
        .count();
    at += open;
    at += skip_note_word(&chars[at..]);
    let first = *chars.get(at)?;
    let (value, read) = read_mark(&chars[at..])?;
    at += read;
    let next = chars.get(at).copied();
    let closed = next.is_none_or(|ch| is_close_bracket(ch) || matches!(ch, '.' | ':' | ')'));
    // "A man…" opens with a word and not with note "a".
    if first.is_alphabetic() && !closed {
        return None;
    }
    if open > 0 && !next.is_some_and(is_close_bracket) {
        return None;
    }
    while chars
        .get(at)
        .is_some_and(|&ch| is_close_bracket(ch) || matches!(ch, '.' | ':'))
    {
        at += 1;
    }
    let taken = chars[..at].iter().filter(|&&ch| counts(ch)).count() as u32;
    Some((value, taken))
}

/// An arrow or a word that only takes the reader back.
fn is_return_text(text: &str) -> bool {
    let core: String = text
        .chars()
        .filter(|&ch| counts(ch) && !is_open_bracket(ch) && !is_close_bracket(ch))
        .filter(|&ch| !matches!(ch, '\u{fe0e}' | '\u{fe0f}'))
        .collect::<String>()
        .to_lowercase();
    if core.is_empty() {
        return false;
    }
    core.chars().all(|ch| {
        matches!(
            ch,
            '↩' | '↑' | '↵' | '⏎' | '←' | '⇑' | '⇧' | '⤴' | '↖' | '^' | '«' | '⬆' | '⮌'
        )
    }) || matches!(
        core.as_str(),
        "back"
            | "return"
            | "backtotext"
            | "returntotext"
            | "назад"
            | "вернуться"
            | "обратно"
            | "повернутися"
            | "zurück"
            | "retour"
            | "volver"
    )
}

fn is_notes_title(text: &str) -> bool {
    let title: String = text
        .chars()
        .filter(|ch| ch.is_alphabetic() || *ch == ' ')
        .collect::<String>()
        .trim()
        .to_lowercase();
    matches!(
        title.as_str(),
        "notes"
            | "note"
            | "footnotes"
            | "endnotes"
            | "end notes"
            | "references"
            | "примечания"
            | "примечание"
            | "сноски"
            | "комментарии"
            | "примечания и комментарии"
            | "примітки"
            | "виноски"
            | "коментарі"
            | "anmerkungen"
            | "fußnoten"
            | "notas"
            | "przypisy"
            | "poznámky"
            | "bemerkungen"
            | "הערות"
            | "ملاحظات"
            | "الهوامش"
            | "注释"
            | "註釋"
            | "注"
            | "脚注"
    )
}

/// `page_12`, `pg12`, `pageMap_318`: anchors that number the pages of the printed book.
fn is_page_id(id: &str) -> bool {
    let lower = id.to_ascii_lowercase();
    let Some(rest) = [
        "pagemap",
        "pagebreak",
        "pagina",
        "seite",
        "page",
        "pg",
        "folio",
    ]
    .iter()
    .find_map(|prefix| lower.strip_prefix(prefix)) else {
        return false;
    };
    let rest = rest.trim_start_matches(['_', '-', '.', ':']);
    !rest.is_empty()
        && rest
            .chars()
            .all(|ch| ch.is_ascii_digit() || matches!(ch, 'i' | 'v' | 'x' | 'l' | 'c' | '_' | '-'))
}

// --------------------------------------------------------------------------- Document scan

#[derive(Debug)]
struct Block {
    /// Counted characters of the whole document before the block and after it.
    from: u32,
    to: u32,
    /// Start of the paragraph; differs from `from` only after a `<br>`.
    paragraph_from: u32,
    link_chars: u32,
    links: u32,
    heading: bool,
    after_break: bool,
    semantic: bool,
    hinted: bool,
    container: u32,
    class: u64,
    /// Marks the block may be known by: its first characters, its first inline element, its number.
    leads: Vec<String>,
    lead_chars: u32,
    /// A mark in running text of the block that leads somewhere.
    refers: bool,
    /// Its anchor marks the beginning of a note.
    starts_note: bool,
}

impl Block {
    fn chars(&self) -> u32 {
        self.to - self.from
    }

    fn only_lead(&self) -> bool {
        self.lead_chars > 0 && self.lead_chars >= self.chars()
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum ContainerKind {
    Body,
    Group,
    /// One thing by itself: a list item, an aside, a table row.
    Item,
    /// Holds text directly.
    Leaf,
}

#[derive(Debug)]
struct Container {
    parent: u32,
    kind: ContainerKind,
    first: u32,
    end: u32,
}

#[derive(Debug)]
struct Anchor {
    block: u32,
    /// Counted characters between the start of the block and the anchor.
    offset: u32,
    /// Blocks that the element with the id contains completely, exclusive; `block` when none.
    end: u32,
    /// The book itself marks this element as one note, so nothing after it belongs to the note.
    whole: bool,
    page: bool,
    semantic: bool,
    hinted: bool,
}

#[derive(Debug)]
struct Link {
    key: String,
    text: String,
    marker: Option<Marker>,
    block: u32,
    offset: u32,
    chars: u32,
    raised: bool,
    explicit: bool,
    returns: bool,
    /// No space between the link and the word before it.
    glued: bool,
}

/// One document of a book, reduced to what the search for notes needs.
#[derive(Debug, Default)]
pub(crate) struct DocScan {
    blocks: Vec<Block>,
    containers: Vec<Container>,
    anchors: HashMap<String, Anchor>,
    links: Vec<Link>,
    /// Looks of the paragraphs that carry note marks, which makes them the text of the book.
    text_classes: HashSet<u64>,
    /// How many paragraphs the longest note of the document adds after its first one.
    usual_continuation: u32,
}

struct OpenBlock {
    from: u32,
    paragraph_from: u32,
    link_chars: u32,
    links: u32,
    heading: bool,
    after_break: bool,
    semantic: bool,
    hinted: bool,
    container: u32,
    class: u64,
    lead_source: String,
    first_inline: Option<String>,
    ordinal: Option<u32>,
    last: Option<char>,
}

struct OpenLink {
    key: Option<String>,
    from: u32,
    block: u32,
    offset: u32,
    glued: bool,
}

#[derive(Clone, Copy, Default)]
struct Scope {
    semantic: bool,
    hinted: bool,
    raised: bool,
    heading: bool,
}

struct Scanner<'a, F: FnMut(&str) -> Option<String>> {
    doc: &'a Document,
    resolve: F,
    out: DocScan,
    total: u32,
    current: Option<OpenBlock>,
    container: u32,
    ordinal: Option<u32>,
    /// Next number of every ordered list that is still open.
    ordinals: HashMap<usize, u32>,
    notes_zone: bool,
    file_hint: bool,
    fb2: bool,
}

fn block_kind(name: &str) -> Option<ContainerKind> {
    Some(match name {
        "body" | "book" | "bodymatter" | "main" => ContainerKind::Body,
        "p" | "h1" | "h2" | "h3" | "h4" | "h5" | "h6" | "hd" | "dt" | "pre" | "caption"
        | "figcaption" | "center" | "address" | "summary" | "title" | "subtitle" | "v"
        | "text-author" | "date" => ContainerKind::Leaf,
        "li" | "aside" | "dd" | "tr" | "note" | "prodnote" => ContainerKind::Item,
        "div" | "section" | "article" | "blockquote" | "figure" | "ul" | "ol" | "dl" | "table"
        | "tbody" | "thead" | "tfoot" | "td" | "th" | "header" | "footer" | "nav" | "details"
        | "form" | "hr" | "stanza" | "poem" | "epigraph" | "cite" | "empty-line" | "list"
        | "level" | "level1" | "level2" | "level3" | "level4" | "level5" | "level6"
        | "rearmatter" | "frontmatter" => ContainerKind::Group,
        _ => return None,
    })
}

fn class_hash(name: &str, class: &str) -> u64 {
    let mut hash = 0xcbf2_9ce4_8422_2325_u64;
    for byte in name.bytes().chain([b'.']).chain(class.bytes()) {
        hash = (hash ^ u64::from(byte)).wrapping_mul(0x0100_0000_01b3);
    }
    hash
}

fn raised_class(class: &str) -> bool {
    class
        .split(java_is_whitespace)
        .any(|token| matches!(token, "sup" | "super" | "superscript" | "Superscript"))
}

/// Reduces `doc` to its blocks, anchors and links. `resolve` turns an `href` into a target key.
pub(crate) fn scan_document(
    doc: &Document,
    body: usize,
    file_name: &str,
    resolve: impl FnMut(&str) -> Option<String>,
) -> DocScan {
    let mut scanner = Scanner::new(doc, file_has_note_hint(file_name), resolve);
    scanner.walk(body, Scope::default());
    scanner.finish()
}

/// Reduces the text of an FB2 book: its first `<body>` is the book, the others hold its notes.
pub(crate) fn scan_fb2(doc: &Document) -> DocScan {
    let mut scanner = Scanner::new(doc, false, |href| {
        href.starts_with('#').then(|| href.to_owned())
    });
    scanner.fb2 = true;
    let mut notes = false;
    for node in 0..doc.nodes.len() {
        if doc.element_name(node) == Some("body") {
            scanner.walk(
                node,
                Scope {
                    semantic: notes,
                    hinted: notes,
                    ..Scope::default()
                },
            );
            notes = true;
        }
    }
    scanner.finish()
}

fn link_target(doc: &Document, node: usize) -> Option<&str> {
    let Kind::Element { attrs, .. } = &doc.nodes[node].kind else {
        return None;
    };
    attrs
        .iter()
        .find(|(key, _)| key.eq_ignore_ascii_case("href"))
        .or_else(|| {
            attrs.iter().find(|(key, value)| {
                !value.is_empty()
                    && key
                        .rsplit_once(':')
                        .is_some_and(|(_, name)| name.eq_ignore_ascii_case("href"))
            })
        })
        .map(|(_, value)| value.trim())
}

impl<'a, F: FnMut(&str) -> Option<String>> Scanner<'a, F> {
    fn new(doc: &'a Document, file_hint: bool, resolve: F) -> Self {
        Self {
            doc,
            resolve,
            out: DocScan::default(),
            total: 0,
            current: None,
            container: NO_CONTAINER,
            ordinal: None,
            ordinals: HashMap::new(),
            notes_zone: false,
            file_hint,
            fb2: false,
        }
    }

    fn finish(mut self) -> DocScan {
        self.close_block();
        self.out.find_note_starts();
        self.out
    }
}

fn file_has_note_hint(file_name: &str) -> bool {
    let stem = file_name.rsplit('/').next().unwrap_or(file_name);
    let stem = stem.split('.').next().unwrap_or(stem);
    has_note_hint(&[Some(stem)])
        || stem.split(|ch: char| !ch.is_alphabetic()).any(|token| {
            ["notes", "footnotes", "endnotes", "primechaniya", "snoski"]
                .iter()
                .any(|word| token.eq_ignore_ascii_case(word))
        })
}

impl<F: FnMut(&str) -> Option<String>> Scanner<'_, F> {
    /// `<cite>` is a quotation of its own in FB2 and a few words of a sentence in HTML.
    fn kind_of(&self, name: &str) -> Option<ContainerKind> {
        block_kind(name).filter(|_| self.fb2 || name != "cite")
    }

    fn next_block(&self) -> u32 {
        self.out.blocks.len() as u32
    }

    fn offset(&self) -> u32 {
        self.current.as_ref().map_or(0, |b| self.total - b.from)
    }

    fn close_block(&mut self) {
        let Some(open) = self.current.take() else {
            return;
        };
        if self.total == open.from {
            return;
        }
        let mut leads = Vec::new();
        let mut lead_chars = 0;
        if let Some((value, taken)) = lead_mark(&open.lead_source) {
            leads.push(value);
            lead_chars = taken;
        }
        if let Some(marker) = open.first_inline.as_deref().and_then(marker_of) {
            lead_chars = lead_chars.max(counted_chars(open.first_inline.as_deref().unwrap_or("")));
            if !leads.contains(&marker.value) {
                leads.push(marker.value);
            }
        }
        if let Some(ordinal) = open.ordinal {
            let value = ordinal.to_string();
            if !leads.contains(&value) {
                leads.push(value);
            }
        }
        if open.heading {
            self.notes_zone = is_notes_title(&open.lead_source);
        }
        self.out.blocks.push(Block {
            from: open.from,
            to: self.total,
            paragraph_from: open.paragraph_from,
            link_chars: open.link_chars,
            links: open.links,
            heading: open.heading,
            after_break: open.after_break,
            semantic: open.semantic,
            hinted: open.hinted || self.notes_zone,
            container: open.container,
            class: open.class,
            leads,
            lead_chars,
            refers: false,
            starts_note: false,
        });
    }

    fn open_block(&mut self, node: usize, scope: Scope, paragraph_from: Option<u32>) {
        let mut class = 0;
        let mut at = Some(node);
        while let Some(element) = at {
            let name = self.doc.normal_name(element);
            if self.kind_of(&name).is_some() {
                class = class_hash(&name, self.doc.attr_or_empty(element, "class"));
                break;
            }
            at = self.doc.parent_element(element);
        }
        self.current = Some(OpenBlock {
            from: self.total,
            paragraph_from: paragraph_from.unwrap_or(self.total),
            link_chars: 0,
            links: 0,
            heading: scope.heading,
            after_break: paragraph_from.is_some(),
            semantic: scope.semantic,
            hinted: scope.hinted || self.file_hint,
            container: self.container,
            class,
            lead_source: String::new(),
            first_inline: None,
            ordinal: self.ordinal.take(),
            last: None,
        });
    }

    fn text(&mut self, node: usize, text: &str, scope: Scope) {
        if self.current.is_none() {
            if !text.chars().any(counts) {
                return;
            }
            let parent = self.doc.parent_element(node).unwrap_or(node);
            self.open_block(parent, scope, None);
        }
        let Some(open) = self.current.as_mut() else {
            return;
        };
        for ch in text.chars() {
            if counts(ch) {
                self.total += 1;
            }
            if open.lead_source.len() < MAX_LEAD_SOURCE_CHARS {
                open.lead_source.push(ch);
            }
            open.last = Some(ch);
        }
    }

    fn walk(&mut self, root: usize, outer: Scope) {
        enum Step {
            Enter(usize, Scope),
            Leave(usize, Leaving),
        }
        struct Leaving {
            container: Option<(u32, u32)>,
            link: Option<OpenLink>,
            ids: Vec<String>,
            /// The element started the block, so its text may be the block's mark.
            leads: bool,
            raised: bool,
        }
        let mut steps = vec![Step::Enter(root, outer)];
        while let Some(step) = steps.pop() {
            match step {
                Step::Enter(node, mut scope) => {
                    match &self.doc.nodes[node].kind {
                        Kind::Text(text) | Kind::Cdata(text) => {
                            self.text(node, text, scope);
                            continue;
                        }
                        Kind::Element { .. } => {}
                        _ => continue,
                    }
                    let meta = self.doc.node_meta(node);
                    let name = self.doc.normal_name(node).into_owned();
                    if matches!(
                        name.as_str(),
                        "script"
                            | "style"
                            | "head"
                            | "template"
                            | "math"
                            | "svg"
                            | "rt"
                            | "rp"
                            | "noscript"
                    ) || self.doc.attr(node, "hidden").is_some()
                    {
                        self.register_hidden_ids(node);
                        continue;
                    }
                    if meta.tag_flags & TAG_BR != 0 {
                        if let Some(open) = &self.current {
                            let paragraph_from = open.paragraph_from;
                            if self.total > open.from {
                                self.close_block();
                                self.open_block(node, scope, Some(paragraph_from));
                            }
                        }
                        continue;
                    }
                    let class = self.doc.attr_or_empty(node, "class");
                    scope.semantic |= meta.attr_flags & ATTR_IS_SEMANTIC_NOTE_CONTAINER != 0;
                    scope.hinted |=
                        meta.attr_flags & (ATTR_HAS_NOTE_HINT | ATTR_NOTE_COLLECTION_TOKEN) != 0
                            && meta.tag_flags & TAG_A == 0;
                    scope.raised |= meta.tag_flags & TAG_SUP != 0 || raised_class(class);
                    scope.heading |= meta.tag_flags & TAG_HEADING != 0
                        || self.fb2 && matches!(name.as_str(), "title" | "subtitle");
                    let kind = self.kind_of(&name);
                    let mut leaving = Leaving {
                        container: None,
                        link: None,
                        ids: Vec::new(),
                        leads: false,
                        raised: scope.raised,
                    };
                    if let Some(kind) = kind {
                        self.close_block();
                        let parent = self.container;
                        self.container = self.out.containers.len() as u32;
                        let first = self.next_block();
                        self.out.containers.push(Container {
                            parent,
                            kind,
                            first,
                            end: first,
                        });
                        leaving.container = Some((self.container, parent));
                        if name == "li" {
                            self.ordinal = self.list_ordinal(node);
                        }
                    } else {
                        leaving.leads = self.offset() == 0
                            && self
                                .current
                                .as_ref()
                                .is_none_or(|b| b.first_inline.is_none());
                    }
                    let marked = meta.attr_flags & ATTR_IS_SEMANTIC_NOTE_CONTAINER != 0;
                    let whole =
                        marked && matches!(kind, Some(ContainerKind::Item | ContainerKind::Group));
                    self.register_ids(node, scope, whole, &mut leaving.ids);
                    if meta.tag_flags & TAG_A != 0 {
                        if let Some(href) = link_target(self.doc, node) {
                            let key = (!href.is_empty()).then(|| (self.resolve)(href)).flatten();
                            leaving.link = Some(OpenLink {
                                key,
                                from: self.total,
                                block: self.next_block(),
                                offset: self.offset(),
                                glued: self
                                    .current
                                    .as_ref()
                                    .and_then(|open| open.last)
                                    .is_some_and(|ch| !java_is_whitespace(ch) && ch != '\u{a0}'),
                            });
                        }
                    }
                    steps.push(Step::Leave(node, leaving));
                    let start = steps.len();
                    let mut child = self.doc.nodes[node].first_child;
                    while let Some(id) = child {
                        steps.push(Step::Enter(id, scope));
                        child = self.doc.nodes[id].next_sibling;
                    }
                    steps[start..].reverse();
                }
                Step::Leave(node, leaving) => {
                    if leaving.container.is_some() {
                        self.close_block();
                    }
                    let closed = self.next_block();
                    if let Some(link) = leaving.link {
                        self.finish_link(node, link, leaving.raised);
                    }
                    if leaving.leads {
                        let taken = self.offset();
                        if let Some(open) = self.current.as_mut() {
                            if taken > 0 && taken <= 8 && open.first_inline.is_none() {
                                open.first_inline = Some(open.lead_source.clone());
                            }
                        }
                    }
                    for id in leaving.ids {
                        if let Some(anchor) = self.out.anchors.get_mut(&id) {
                            if anchor.offset == 0 {
                                anchor.end = closed.max(anchor.block);
                            }
                        }
                    }
                    if let Some((container, parent)) = leaving.container {
                        self.out.containers[container as usize].end = closed;
                        self.container = parent;
                    }
                }
            }
        }
    }

    fn list_ordinal(&mut self, item: usize) -> Option<u32> {
        let list = self.doc.parent_element(item)?;
        if self.doc.normal_name(list) != "ol" {
            return None;
        }
        let number = |node: usize, name: &str| {
            self.doc
                .attr(node, name)
                .and_then(|value| value.trim().parse::<u32>().ok())
        };
        let current = number(item, "value").unwrap_or_else(|| {
            self.ordinals
                .get(&list)
                .copied()
                .unwrap_or_else(|| number(list, "start").unwrap_or(1))
        });
        self.ordinals.insert(list, current.saturating_add(1));
        Some(current)
    }

    fn register_hidden_ids(&mut self, node: usize) {
        self.register_ids(node, Scope::default(), false, &mut Vec::new());
    }

    fn register_ids(
        &mut self,
        node: usize,
        scope: Scope,
        whole: bool,
        registered: &mut Vec<String>,
    ) {
        let meta = self.doc.node_meta(node);
        let id = self.doc.attr_or_empty(node, "id");
        let id = if id.is_empty() {
            self.doc.attr_or_empty(node, "xml:id")
        } else {
            id
        };
        let name = if meta.tag_flags & TAG_A != 0 {
            self.doc.attr_or_empty(node, "name")
        } else {
            ""
        };
        if id.is_empty() && name.is_empty() {
            return;
        }
        let page = ["epub:type", "role", "class"].iter().any(|key| {
            self.doc
                .attr_or_empty(node, key)
                .split(java_is_whitespace)
                .any(|token| {
                    matches!(
                        token,
                        "pagebreak" | "doc-pagebreak" | "pagenum" | "page-number"
                    )
                })
        });
        for id in [id, name] {
            if id.is_empty() || self.out.anchors.contains_key(id) {
                continue;
            }
            let block = self.next_block();
            self.out.anchors.insert(
                id.to_owned(),
                Anchor {
                    block,
                    offset: self.offset(),
                    end: block,
                    whole,
                    page: page || is_page_id(id),
                    semantic: scope.semantic,
                    hinted: scope.hinted || has_note_hint(&[Some(id)]),
                },
            );
            registered.push(id.to_owned());
        }
    }

    fn finish_link(&mut self, node: usize, link: OpenLink, raised: bool) {
        let chars = self.total - link.from;
        if let Some(open) = self.current.as_mut() {
            if link.block == self.out.blocks.len() as u32 {
                open.link_chars += chars;
                open.links += 1;
            }
        }
        let Some(key) = link.key else {
            return;
        };
        let meta = self.doc.node_meta(node);
        let text = self.doc.jsoup_text(node);
        let marker = marker_of(&text);
        let role_back = ["epub:type", "role", "class", "rel"].iter().any(|name| {
            self.doc
                .attr_or_empty(node, name)
                .split(java_is_whitespace)
                .any(|token| {
                    let token = token.to_ascii_lowercase();
                    token.contains("backlink") || token.contains("backref") || token == "referrer"
                })
        });
        let superscript =
            !text.is_empty() && text.chars().any(|ch| superscript_digit(ch).is_some());
        self.out.links.push(Link {
            key,
            marker,
            block: link.block,
            offset: link.offset,
            chars,
            raised: raised
                || superscript
                || meta.attr_flags & ATTR_ANC_HAS_SUP != 0
                || meta.subtree_flags & SUBTREE_HAS_SUP != 0,
            explicit: meta.attr_flags
                & (ATTR_EPUB_NOTEREF
                    | ATTR_ROLE_DOC_NOTEREF
                    | ATTR_TYPE_IS_NOTE
                    | ATTR_HAS_NOTE_HINT)
                != 0,
            returns: role_back || is_return_text(&text),
            glued: link.glued,
            text,
        });
    }
}

impl DocScan {
    fn find_note_starts(&mut self) {
        for link in &self.links {
            if let Some(block) = self.blocks.get_mut(link.block as usize) {
                if link.marker.is_some() && link.offset > block.lead_chars && !link.returns {
                    block.refers = true;
                }
            }
        }
        let opened_by_link: Vec<bool> = {
            let mut opened = vec![false; self.blocks.len()];
            for link in &self.links {
                if let Some(block) = self.blocks.get(link.block as usize) {
                    if link.offset <= block.lead_chars && link.chars < block.chars() {
                        opened[link.block as usize] = true;
                    }
                }
            }
            opened
        };
        for anchor in self.anchors.values() {
            let Some(block) = self.blocks.get_mut(anchor.block as usize) else {
                continue;
            };
            if !anchor.page
                && !block.heading | block.only_lead()
                && anchor.offset <= block.lead_chars
                && (!block.leads.is_empty()
                    || anchor.semantic
                    || opened_by_link[anchor.block as usize])
            {
                block.starts_note = true;
            }
        }
        self.text_classes = self
            .blocks
            .iter()
            .filter(|block| block.refers)
            .map(|block| block.class)
            .collect();
        let mut previous: Option<usize> = None;
        for index in 0..self.blocks.len() {
            let block = &self.blocks[index];
            if block.starts_note {
                if let Some(start) = previous {
                    let between = &self.blocks[start + 1..index];
                    let class = self.blocks[start].class;
                    if between.iter().all(|b| self.may_continue(class, b)) {
                        let extra = between.len() as u32;
                        if extra <= MAX_CONTINUATION_BLOCKS {
                            self.usual_continuation = self.usual_continuation.max(extra);
                        }
                    }
                }
                previous = Some(index);
            } else if block.heading {
                previous = None;
            }
        }
    }

    /// Whether `block` can be a further paragraph of a note that looks like `class`.
    fn may_continue(&self, class: u64, block: &Block) -> bool {
        !block.heading
            && !block.refers
            && (block.class == class || !self.text_classes.contains(&block.class))
    }

    fn at_block_start(&self, anchor: &Anchor) -> bool {
        self.blocks
            .get(anchor.block as usize)
            .is_some_and(|block| anchor.offset <= block.lead_chars)
    }

    fn is_inside(&self, mut container: u32, region: u32) -> bool {
        while container != NO_CONTAINER {
            if container == region {
                return true;
            }
            container = self.containers[container as usize].parent;
        }
        region == NO_CONTAINER
    }

    /// Blocks of the note that starts at `anchor`; none when its element has no text.
    fn extent(&self, anchor: &Anchor) -> (u32, u32) {
        let first = anchor.block;
        let count = self.blocks.len() as u32;
        let lead = &self.blocks[first as usize];
        let mut end = first + 1;
        let spans_note = |from: u32, to: u32| {
            self.blocks[from as usize..to as usize]
                .iter()
                .any(|b| b.starts_note || b.heading)
        };
        let has_words = |to: u32| {
            self.blocks[first as usize..to as usize]
                .iter()
                .any(|b| !b.only_lead())
        };
        // The element with the id holds the whole note.
        if anchor.whole {
            return (first, anchor.end.max(first));
        }
        if anchor.end > end {
            end = anchor.end;
            if has_words(end) {
                return (first, end);
            }
        }
        // The anchor stands inside a list item, an aside, a box of its own.
        let mut region = lead.container;
        while region != NO_CONTAINER {
            let container = &self.containers[region as usize];
            if container.kind == ContainerKind::Body || container.first != first {
                break;
            }
            if container.end > end {
                let small = container.end - first <= MAX_CONTINUATION_BLOCKS;
                if spans_note(first + 1, container.end)
                    || !(small || container.kind == ContainerKind::Item)
                {
                    break;
                }
                end = container.end;
            }
            if container.kind == ContainerKind::Item && has_words(end) {
                return (first, end);
            }
            region = container.parent;
        }
        // Paragraphs that follow and belong to it.
        let bare = !has_words(end);
        let class = self.blocks[end as usize - 1].class;
        let mut stop = end;
        while stop < count {
            let block = &self.blocks[stop as usize];
            if block.heading || block.starts_note || !self.is_inside(block.container, region) {
                break;
            }
            stop += 1;
        }
        let before_next_note = stop < count && self.blocks[stop as usize].starts_note;
        let limit = if before_next_note {
            MAX_CONTINUATION_BLOCKS
        } else {
            self.usual_continuation.max(u32::from(bare))
        };
        let mut added = 0;
        while end < stop && added < limit {
            let block = &self.blocks[end as usize];
            let number_alone = bare && added == 0;
            if !number_alone
                && !(self.may_continue(class, block) && (before_next_note || block.class == class))
            {
                break;
            }
            end += 1;
            added += 1;
        }
        (first, end)
    }

    fn span(&self, anchor: &Anchor) -> Option<NoteSpan> {
        self.blocks.get(anchor.block as usize)?;
        let (first, end) = self.extent(anchor);
        if end <= first {
            return None;
        }
        let from = &self.blocks[first as usize];
        Some(NoteSpan {
            skip: from.from - from.paragraph_from,
            chars: self.blocks[end as usize - 1].to - from.from,
        })
    }

    /// The text of the note with this id.
    pub(crate) fn note_span(&self, id: &str) -> Option<NoteSpan> {
        self.span(self.anchors.get(id)?)
    }

    /// Links that could be notes and therefore need their target document.
    fn candidates(&self) -> impl Iterator<Item = &Link> {
        self.links.iter().filter(|link| {
            !link.returns
                && link.key.contains('#')
                && self.blocks.get(link.block as usize).is_some_and(|block| {
                    link.explicit || link.marker.is_some() || link.chars < block.chars()
                })
        })
    }

    /// Documents that hold the targets of possible notes.
    pub(crate) fn target_paths(&self) -> impl Iterator<Item = &str> {
        self.candidates()
            .filter_map(|link| link.key.split_once('#').map(|(path, _)| path))
    }
}

/// A scanned document and its place in the reading order.
#[derive(Clone, Copy)]
pub(crate) struct Place<'a> {
    pub path: &'a str,
    pub order: usize,
    pub scan: &'a DocScan,
}

/// `None` when the target is not in the scan: the markup of the link alone has to decide then.
fn judge(source: Place<'_>, link: &Link, target: Place<'_>, id: &str) -> Option<NoteUse> {
    let anchor = target.scan.anchors.get(id)?;
    let goal = target.scan.blocks.get(anchor.block as usize)?;
    let from = source.scan.blocks.get(link.block as usize)?;
    if link.returns {
        return Some(NoteUse::Plain);
    }
    let marked = link.marker.is_some();
    let bracketed = link.marker.as_ref().is_some_and(|m| m.bracketed);
    let same_mark = link
        .marker
        .as_ref()
        .is_some_and(|m| goal.leads.contains(&m.value));
    let at_start = target.scan.at_block_start(anchor);
    let forward = (source.order, link.block) < (target.order, anchor.block);
    // From a note back to the text. A note may still mention an earlier note.
    if from.starts_note && !forward && (link.offset <= from.lead_chars || !goal.starts_note) {
        return Some(NoteUse::Plain);
    }
    if from.starts_note && link.offset <= from.lead_chars && !at_start {
        return Some(NoteUse::Plain);
    }
    let accepted = if link.explicit {
        true
    } else {
        let (first, end) = target.scan.extent(anchor);
        // A marked note may hold a picture and no text.
        let chars = if end > first {
            target.scan.blocks[end as usize - 1].to - goal.from
        } else {
            0
        };
        let note = &target.scan.blocks[first as usize..end as usize];
        // Both ends of such a pair answer each other; the note is the one that comes later.
        let answered = (forward || goal.semantic || goal.hinted)
            && note_answers(source, link, target, first, end);
        let whole_line = !from.after_break && link.chars >= from.chars();
        let list_of_links =
            from.links >= 4 && from.link_chars * 10 >= from.chars() * 6 && !from.refers_in_text();
        // A number alone above text that just goes on is a chapter, unless the link looks like a mark.
        let next = target.scan.blocks.get(end as usize);
        let chapter = goal.only_lead()
            && !(link.raised || bracketed)
            && (goal.heading || next.is_some_and(|b| !b.starts_note && !b.heading));
        // A note that the book marks as one may well begin with a heading.
        let title = !anchor.whole
            && (chapter && !answered || goal.heading && !(goal.only_lead() && same_mark));
        let only_links = !note.is_empty() && note.iter().all(|b| b.link_chars >= b.chars());
        let strong =
            anchor.semantic || goal.semantic || answered || same_mark && (link.raised || bracketed);
        let likely = same_mark
            || marked && (link.raised || bracketed)
            || (marked || link.raised) && (goal.hinted || anchor.hinted);
        at_start
            && !title
            && !only_links
            && (!anchor.page || answered)
            && !(whole_line && !(link.raised || bracketed && (same_mark || answered)))
            && !(list_of_links && !link.raised && !bracketed)
            && (strong && chars <= MAX_NOTE_CHARS
                || likely && chars <= MAX_PLAIN_NOTE_CHARS && end - first <= MAX_PLAIN_NOTE_BLOCKS)
    };
    if !accepted {
        return Some(NoteUse::Plain);
    }
    let mark = marked && (link.raised || bracketed || link.explicit || link.glued);
    let short = link.chars <= 8 && (link.raised || link.explicit);
    Some(if mark || short {
        NoteUse::Reference
    } else {
        NoteUse::Linked
    })
}

impl Block {
    /// Words outside of links, enough for a sentence with marks in it.
    fn refers_in_text(&self) -> bool {
        self.chars() - self.link_chars >= 24
    }
}

/// Whether the note links back to the place it was opened from.
fn note_answers(source: Place<'_>, link: &Link, target: Place<'_>, first: u32, end: u32) -> bool {
    target.scan.links.iter().any(|back| {
        if back.block < first || back.block >= end {
            return false;
        }
        let Some((path, id)) = back.key.split_once('#') else {
            return false;
        };
        path == source.path
            && source
                .scan
                .anchors
                .get(id)
                .is_some_and(|anchor| anchor.block == link.block)
    })
}

/// Verdicts of one document, by target key and text of the link.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub(crate) struct DocNotes {
    uses: HashMap<String, Vec<(String, NoteUse)>>,
}

impl DocNotes {
    /// `None` when the book does not contain the target.
    pub(crate) fn note_use(&self, key: &str, text: &str) -> Option<NoteUse> {
        self.uses
            .get(key)?
            .iter()
            .find(|(known, _)| known == text)
            .map(|&(_, note)| note)
    }

    pub(crate) fn leads_to_note(&self, key: &str) -> bool {
        self.uses
            .get(key)
            .is_some_and(|uses| uses.iter().any(|(_, note)| *note != NoteUse::Plain))
    }

    pub(crate) fn iter(&self) -> impl Iterator<Item = (&str, &str, NoteUse)> {
        self.uses.iter().flat_map(|(key, uses)| {
            uses.iter()
                .map(move |(text, note)| (key.as_str(), text.as_str(), *note))
        })
    }

    pub(crate) fn is_empty(&self) -> bool {
        self.uses.is_empty()
    }
}

/// Judges every link of an FB2 book, which is one document.
pub(crate) fn judge_fb2(scan: &DocScan) -> DocNotes {
    let book = Place {
        path: "",
        order: 0,
        scan,
    };
    judge_document(book, |path| path.is_empty().then_some(book))
}

/// Judges every link of `source`. `find` returns the scan of a document of the book.
pub(crate) fn judge_document<'a>(
    source: Place<'a>,
    find: impl Fn(&str) -> Option<Place<'a>>,
) -> DocNotes {
    let mut notes = DocNotes::default();
    for link in &source.scan.links {
        let Some((path, id)) = link.key.split_once('#') else {
            continue;
        };
        let Some(note) = find(path).and_then(|target| judge(source, link, target, id)) else {
            continue;
        };
        let uses = notes.uses.entry(link.key.clone()).or_default();
        if let Some(known) = uses.iter_mut().find(|(text, _)| *text == link.text) {
            // The same mark twice: the clearer use decides, in whatever order they stand.
            if note as u8 > known.1 as u8 {
                known.1 = note;
            }
        } else {
            uses.push((link.text.clone(), note));
        }
    }
    notes
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::chapter_markup;

    /// A book of `(path, markup)`; links are resolved inside one folder.
    struct Book(Vec<(&'static str, DocScan)>);

    impl Book {
        fn new(documents: &[(&'static str, &str)]) -> Self {
            Self(
                documents
                    .iter()
                    .map(|&(path, markup)| {
                        let doc = chapter_markup::parse(markup, false).unwrap();
                        let body = doc.body_or_book(false).unwrap();
                        let scan = scan_document(&doc, body, path, |href| {
                            let (file, id) = href.split_once('#')?;
                            let file = if file.is_empty() { path } else { file };
                            Some(format!("{file}#{id}"))
                        });
                        (path, scan)
                    })
                    .collect(),
            )
        }

        fn place(&self, path: &str) -> Option<Place<'_>> {
            self.0
                .iter()
                .position(|(known, _)| *known == path)
                .map(|order| Place {
                    path: self.0[order].0,
                    order,
                    scan: &self.0[order].1,
                })
        }

        fn note_use(&self, path: &str, key: &str, text: &str) -> Option<NoteUse> {
            judge_document(self.place(path).unwrap(), |path| self.place(path)).note_use(key, text)
        }

        fn chars(&self, path: &str, id: &str) -> u32 {
            self.place(path).unwrap().scan.note_span(id).unwrap().chars
        }
    }

    const STORY: &str = "The story goes on with quite a few more words in it.";

    #[test]
    fn marks_are_reduced_to_what_names_the_note() {
        for (text, value, bracketed) in [
            ("[3]", "3", true),
            ("3.", "3", false),
            ("\u{a0}³ ", "3", false),
            ("(012)", "12", true),
            ("{4}", "4", true),
            ("**", "**", false),
            ("†", "†", false),
            ("[iv]", "iv", true),
            ("b", "b", false),
            ("12a", "12a", false),
            ("1.14", "1.14", false),
            ("٣", "3", false),
            ("[прим. 5]", "5", true),
            ("note 7", "7", false),
        ] {
            let marker = marker_of(text).unwrap_or_else(|| panic!("{text}"));
            assert_eq!(
                (marker.value.as_str(), marker.bracketed),
                (value, bracketed),
                "{text}"
            );
        }
        for text in ["", "[]", "Chapter 3", "the", "1234567", "see 3", "—"] {
            assert_eq!(marker_of(text), None, "{text}");
        }
        assert_eq!(lead_mark("[27] Ad M. Caes"), Some(("27".to_owned(), 4)));
        assert_eq!(lead_mark("13Смотри"), Some(("13".to_owned(), 2)));
        assert_eq!(lead_mark("A man walked"), None);
        assert_eq!(lead_mark("a) first"), Some(("a".to_owned(), 2)));
    }

    #[test]
    fn converted_fb2_marks_without_any_semantics_open_notes() {
        let book = Book::new(&[
            (
                "ch1.xhtml",
                &format!(
                    r#"<html><body><p>Word<a href="ch2.xhtml#id40" class="a">[3]</a> goes on.</p>
                       <p>{STORY}<a href="ch2.xhtml#id41">[4]</a></p></body></html>"#
                ),
            ),
            (
                "ch2.xhtml",
                r#"<html><body><div class="title1"><p>Notes</p></div>
                   <span id="id40"><div class="title4"><p class="p">3</p></div><p class="p1">First one.</p><p class="p1">And more.</p></span>
                   <span id="id41"><div class="title4"><p class="p">4</p></div><p class="p1">Second.</p></span>
                   </body></html>"#,
            ),
        ]);
        assert_eq!(
            book.note_use("ch1.xhtml", "ch2.xhtml#id40", "[3]"),
            Some(NoteUse::Reference)
        );
        assert_eq!(
            book.note_use("ch1.xhtml", "ch2.xhtml#id41", "[4]"),
            Some(NoteUse::Reference)
        );
        assert_eq!(book.chars("ch2.xhtml", "id40"), 1 + 9 + 8);
        assert_eq!(book.chars("ch2.xhtml", "id41"), 1 + 7);
    }

    #[test]
    fn a_note_ends_where_its_own_element_ends() {
        let book = Book::new(&[(
            "c.xhtml",
            r##"<html><body><div>
               <p>Text<a epub:type="noteref" href="#one">1</a>, more<a epub:type="noteref" href="#empty">2</a>, and more<a epub:type="noteref" href="#rich">3</a>.</p>
               <aside epub:type="footnote" id="one"><p>Note one.</p></aside>
               <p id="after">The text goes on.</p>
               <aside epub:type="footnote" id="number"><p>Note 100.</p></aside>
               <p>After 100.</p>
               <aside epub:type="footnote" id="empty"><p></p></aside>
               <aside epub:type="footnote" id="rich"><h3>A heading</h3><p>First.</p><blockquote><p>Second.</p></blockquote></aside>
               <p>And on.</p></div></body></html>"##,
        )]);
        assert_eq!(book.chars("c.xhtml", "one"), counted_chars("Note one."));
        assert_eq!(book.chars("c.xhtml", "number"), counted_chars("Note 100."));
        assert_eq!(
            book.chars("c.xhtml", "rich"),
            counted_chars("A headingFirst.Second.")
        );
        let scan = book.place("c.xhtml").unwrap().scan;
        assert!(scan.note_span("empty").is_none());
        assert_eq!(
            book.note_use("c.xhtml", "c.xhtml#one", "1"),
            Some(NoteUse::Reference)
        );
    }

    #[test]
    fn a_marked_note_may_begin_with_a_heading() {
        let book = Book::new(&[
            (
                "c.xhtml",
                r#"<html><body><p>Text<a href="n.xhtml#n6"><sup>[6]</sup></a> goes on, and on<a href="n.xhtml#n7"><sup>[7]</sup></a>.</p></body></html>"#,
            ),
            (
                "n.xhtml",
                r#"<html><body><h1>Notes</h1>
                   <aside id="n6" epub:type="footnote"><h3>A heading</h3><p>The note.</p></aside>
                   <h3 id="n7">A chapter</h3><p>Its text.</p></body></html>"#,
            ),
        ]);
        let of = |key, text| book.note_use("c.xhtml", key, text);
        assert_eq!(of("n.xhtml#n6", "[6]"), Some(NoteUse::Reference));
        assert_eq!(of("n.xhtml#n7", "[7]"), Some(NoteUse::Plain));
        assert_eq!(
            book.chars("n.xhtml", "n6"),
            counted_chars("A headingThe note.")
        );
    }

    #[test]
    fn a_link_back_to_the_text_is_not_a_note() {
        let book = Book::new(&[(
            "c.xhtml",
            r##"<html><body>
               <p id="p1"><sup><a href="#fn1" id="rfn1">1</a></sup>Opens with a mark, and <a id="ren1"></a>a phrase follows.</p>
               <p>Another paragraph<sup><a href="#fn2" id="rfn2">2</a></sup> of the text.</p>
               <p class="note1" id="fn1"><a href="#rfn1">1</a>. <a href="#ren1">a phrase</a> is explained.</p>
               <p class="more"><a href="#rfn1">text</a> This belongs to the first note.</p>
               <p class="note1" id="fn2"><a href="#rfn2">2</a>. Second note, see <a href="#fn1">note 1</a>.</p>
               </body></html>"##,
        )]);
        let of = |key, text| book.note_use("c.xhtml", key, text);
        assert_eq!(of("c.xhtml#fn1", "1"), Some(NoteUse::Reference));
        assert_eq!(of("c.xhtml#fn2", "2"), Some(NoteUse::Reference));
        assert_eq!(of("c.xhtml#rfn1", "1"), Some(NoteUse::Plain));
        assert_eq!(of("c.xhtml#rfn2", "2"), Some(NoteUse::Plain));
        assert_eq!(of("c.xhtml#ren1", "a phrase"), Some(NoteUse::Plain));
        // Words keep their look and still open the card.
        assert_eq!(of("c.xhtml#fn1", "note 1"), Some(NoteUse::Linked));
        assert_eq!(
            book.chars("c.xhtml", "fn1"),
            counted_chars("1. a phrase is explained.text This belongs to the first note.")
        );
    }

    #[test]
    fn an_index_a_contents_page_and_chapters_stay_links() {
        let chapter = format!(
            r#"<html><body><h2 id="c5">5</h2><p>{STORY} <a id="page_318"></a>318 men came.</p></body></html>"#
        );
        let book = Book::new(&[
            (
                "toc.xhtml",
                r#"<html><body><p><a href="ch5.xhtml#c5">5</a></p>
                   <p><a href="ch5.xhtml#c5">1</a> <a href="ch5.xhtml#c5">2</a> <a href="ch5.xhtml#c5">3</a> <a href="ch5.xhtml#c5">5.</a></p></body></html>"#,
            ),
            ("ch5.xhtml", &chapter),
            (
                "index.xhtml",
                r#"<html><body><p>Smith, John, <a href="ch5.xhtml#page_318">318</a>, see <a href="ch5.xhtml#c5">Chapter Five</a></p></body></html>"#,
            ),
        ]);
        for (path, key, text) in [
            ("toc.xhtml", "ch5.xhtml#c5", "5"),
            ("toc.xhtml", "ch5.xhtml#c5", "5."),
            ("index.xhtml", "ch5.xhtml#page_318", "318"),
            ("index.xhtml", "ch5.xhtml#c5", "Chapter Five"),
        ] {
            assert_eq!(
                book.note_use(path, key, text),
                Some(NoteUse::Plain),
                "{key}"
            );
        }
    }

    #[test]
    fn a_long_chapter_is_not_a_note_even_when_the_number_matches() {
        let chapter = format!(
            r#"<html><body><h2 id="c5">5</h2>{}</body></html>"#,
            format!("<p>{STORY}</p>").repeat(300)
        );
        let text = format!(r#"<p>{STORY} See chapter <a href="ch5.xhtml#c5">5</a> for more.</p>"#);
        let book = Book::new(&[("ch1.xhtml", &text), ("ch5.xhtml", &chapter)]);
        assert_eq!(
            book.note_use("ch1.xhtml", "ch5.xhtml#c5", "5"),
            Some(NoteUse::Plain)
        );
    }

    #[test]
    fn notes_between_paragraphs_end_where_the_text_goes_on() {
        let book = Book::new(&[(
            "c.xhtml",
            &format!(
                r##"<html><body><p>{STORY}<a href="#f1">*</a></p>
                <p class="footnote"><a id="f1"/> <a href="#r1">*</a> Short.</p>
                <p>{STORY}</p><p>{STORY}<a href="#f2">**</a></p>
                <p class="footnote"><a id="f2"/> ** Second.</p>
                <p>{STORY}</p></body></html>"##
            ),
        )]);
        assert_eq!(
            book.note_use("c.xhtml", "c.xhtml#f1", "*"),
            Some(NoteUse::Reference)
        );
        assert_eq!(book.chars("c.xhtml", "f1"), counted_chars("* Short."));
        assert_eq!(book.chars("c.xhtml", "f2"), counted_chars("** Second."));
    }

    #[test]
    fn list_items_definitions_and_lines_are_notes_of_their_own() {
        let book = Book::new(&[
            (
                "a.xhtml",
                r#"<p>One<sup><a href="n.xhtml#i2">2</a></sup> two<a href="n.xhtml#d500">500</a>
                   three<a href="n.xhtml#b2">(2)</a> four <a href="n.xhtml#d500">500</a> five.</p>"#,
            ),
            (
                "n.xhtml",
                r##"<html><body><ol><li id="i1">First.</li><li id="i2"><p>Second.</p><p>Still second.</p></li></ol>
                   <dl><dt><a id="d500" href="a.xhtml#x">500.</a></dt><dd>Meaning.</dd><dt><a id="d501">501.</a></dt><dd>Next.</dd></dl>
                   <p><a id="b1"></a>(1) One line.<br/><a id="b2"></a>(2) Another line.<br/><a id="b3"></a>(3) Third.</p>
                   </body></html>"##,
            ),
        ]);
        let of = |key, text| book.note_use("a.xhtml", key, text);
        assert_eq!(of("n.xhtml#i2", "2"), Some(NoteUse::Reference));
        assert_eq!(of("n.xhtml#b2", "(2)"), Some(NoteUse::Reference));
        // The number stands both glued to a word and by itself; the clear use decides.
        assert_eq!(of("n.xhtml#d500", "500"), Some(NoteUse::Reference));
        assert_eq!(
            book.chars("n.xhtml", "i2"),
            counted_chars("Second.Still second.")
        );
        assert_eq!(book.chars("n.xhtml", "d500"), counted_chars("500.Meaning."));
        let line = book.place("n.xhtml").unwrap().scan.note_span("b2").unwrap();
        assert_eq!(
            line,
            NoteSpan {
                skip: counted_chars("(1) One line."),
                chars: counted_chars("(2) Another line."),
            }
        );
    }

    #[test]
    fn declared_notes_are_notes_whatever_they_look_like() {
        let book = Book::new(&[
            (
                "a.xhtml",
                r#"<p>Text <a epub:type="noteref" href="n.xhtml#n1">here</a> and
                   <a epub:type="noteref" href="n.xhtml#n2">2</a>, <a epub:type="noteref" href="gone.xhtml#n3">3</a>.</p>"#,
            ),
            (
                "n.xhtml",
                r#"<section epub:type="endnotes"><ol><li id="n1" epub:type="endnote"><p>Words. <a href="a.xhtml#r1" epub:type="backlink">↩</a></p></li>
                   <li id="n2" epub:type="endnote"><p>Other words.</p></li></ol></section>"#,
            ),
        ]);
        let of = |key, text| book.note_use("a.xhtml", key, text);
        assert_eq!(of("n.xhtml#n1", "here"), Some(NoteUse::Reference));
        assert_eq!(of("n.xhtml#n2", "2"), Some(NoteUse::Reference));
        assert_eq!(of("gone.xhtml#n3", "3"), None);
        assert_eq!(
            book.note_use("n.xhtml", "a.xhtml#r1", "↩"),
            None,
            "the target does not exist"
        );
    }
}
